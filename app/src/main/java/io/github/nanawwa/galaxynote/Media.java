package io.github.nanawwa.galaxynote;

import android.content.ContentResolver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.util.LruCache;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

final class Media {
    static final String ARCHIVE_EXTENSION = ".galaxynote";
    private static final long MAX_FILE = 192L * 1024 * 1024;
    private static final long MAX_ARCHIVE = 384L * 1024 * 1024;
    final ContentResolver resolver;
    final Library library;
    private final LruCache<String, Bitmap> bitmaps = new LruCache<>(42 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getAllocationByteCount();
        }
    };

    Media(ContentResolver resolver, Library library) {
        this.resolver = resolver;
        this.library = library;
    }

    String name(Uri uri) {
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) return cursor.getString(0);
        }
        return "Imported document";
    }

    String copy(Uri uri, String type) throws IOException {
        String id = Notebook.id() + "." + type;
        File file = library.asset(id);
        boolean success = false;
        try (InputStream input = input(uri); OutputStream output = new FileOutputStream(file)) {
            transfer(input, output, MAX_FILE);
            success = true;
        } finally {
            if (!success) Files.deleteIfExists(file.toPath());
        }
        return id;
    }

    Bitmap cached(String asset, int page) {
        return bitmaps.get(asset + ":" + page);
    }

    Bitmap bitmap(String asset, int page) throws IOException {
        Bitmap image = cached(asset, page);
        if (image != null) return image;
        File file = library.asset(asset);
        if (page >= 0) {
            try (ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfRenderer renderer = new PdfRenderer(descriptor);
                 PdfRenderer.Page rendered = renderer.openPage(page)) {
                float factor = Math.min(3, 1600f / Math.max(rendered.getWidth(), rendered.getHeight()));
                image = Bitmap.createBitmap(Math.max(1, Math.round(rendered.getWidth() * factor)),
                        Math.max(1, Math.round(rendered.getHeight() * factor)), Bitmap.Config.ARGB_8888);
                image.eraseColor(Color.WHITE);
                rendered.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            }
        } else {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            options.inJustDecodeBounds = false;
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 2200) {
                options.inSampleSize *= 2;
            }
            image = BitmapFactory.decodeFile(file.getPath(), options);
            if (image == null) throw new IOException("The image could not be decoded");
        }
        bitmaps.put(asset + ":" + page, image);
        return image;
    }

    Notebook importDocument(Uri uri) throws IOException, JSONException {
        String display = name(uri);
        String filename = display.toLowerCase(Locale.ROOT);
        String mime = resolver.getType(uri);
        if (filename.endsWith(ARCHIVE_EXTENSION) || filename.endsWith(".zip") || "application/zip".equals(mime)) {
            return importArchive(uri);
        }
        String title = display.replaceFirst("\\.[^.]+$", "");
        Notebook note = new Notebook(title.isEmpty() ? "Imported" : title);
        boolean pdf = filename.endsWith(".pdf") || "application/pdf".equals(mime);
        if (!pdf && (mime == null || !mime.startsWith("image/"))
                && !filename.matches(".+\\.(png|gif|jpeg|jpg|webp|heic|heif|bmp)")) {
            throw new IOException("Choose a PDF, image or GalaxyNote archive");
        }

        String asset = copy(uri, pdf ? "pdf" : "image");
        note.kind = pdf ? "pdf" : "image";
        File file = library.asset(asset);
        boolean success = false;
        try {
            if (pdf) {
                try (ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                     PdfRenderer renderer = new PdfRenderer(descriptor)) {
                    if (renderer.getPageCount() == 0 || renderer.getPageCount() > 2500) {
                        throw new IOException("PDF must have between 1 and 2500 pages");
                    }
                    for (int i = 0; i < renderer.getPageCount(); i++) {
                        try (PdfRenderer.Page source = renderer.openPage(i)) {
                            note.pages.add(background(asset, i, source.getWidth(), source.getHeight()));
                        }
                    }
                }
            } else {
                Bitmap image = bitmap(asset, -1);
                note.pages.add(background(asset, -1, image.getWidth(), image.getHeight()));
            }
            success = true;
            return note;
        } finally {
            if (!success) Files.deleteIfExists(file.toPath());
        }
    }

    private Notebook.Page background(String asset, int index, int width, int height) {
        Notebook.Page page = new Notebook.Page();
        page.paper = "blank";
        page.color = Color.WHITE;
        page.background = asset;
        page.pdfPage = index;
        float scale = 1200f / Math.max(width, height);
        page.width = Math.max(64, Math.round(width * scale));
        page.height = Math.max(64, Math.round(height * scale));
        return page;
    }

    void export(Uri uri, Notebook note, int pageIndex, String format, boolean tape) throws IOException, JSONException {
        int[] pages = format.equals("pdf") || format.equals("bitmapPdf")
                ? allPages(note.pages.size()) : new int[]{pageIndex};
        export(uri, note, pageIndex, pages, format, tape);
    }

    void export(Uri uri, Notebook note, int pageIndex, int[] pageIndexes, String format, boolean tape)
            throws IOException, JSONException {
        try (OutputStream output = resolver.openOutputStream(uri, "wt")) {
            if (output == null) throw new IOException("Unable to open destination");
            switch (format) {
                case "archive" -> writeArchive(output, note);
                case "pdf" -> writePdf(output, note, pageIndexes, tape, false);
                case "bitmapPdf" -> writePdf(output, note, pageIndexes, tape, true);
                case "audio" -> {
                    try (InputStream input = Files.newInputStream(library.asset(note.recordings.get(pageIndex).asset()).toPath())) {
                        transfer(input, output, MAX_FILE);
                    }
                }
                default -> writePng(output, note.pages.get(pageIndex), tape);
            }
        }
    }

    private int[] allPages(int count) {
        int[] pages = new int[count];
        for (int i = 0; i < count; i++) pages[i] = i;
        return pages;
    }

    private void writePng(OutputStream output, Notebook.Page page, boolean tape) throws IOException {
        Drawing drawing = new Drawing();
        RectF box = bounds(page, drawing);
        float zoom = Math.min(2, 2500f / Math.max(box.width(), box.height()));
        Bitmap image = Bitmap.createBitmap(Math.max(1, Math.round(box.width() * zoom)),
                Math.max(1, Math.round(box.height() * zoom)), Bitmap.Config.ARGB_8888);
        try {
            render(new Canvas(image), drawing, page, box, zoom, tape);
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new IOException("PNG encoding failed");
        } finally {
            image.recycle();
        }
    }

    private void writePdf(OutputStream output, Notebook note, int[] pageIndexes, boolean tape, boolean bitmap)
            throws IOException {
        Drawing drawing = new Drawing();
        PdfDocument pdf = new PdfDocument();
        try {
            if (pageIndexes.length == 0) throw new IOException("Select at least one page");
            for (int pageNumber = 0; pageNumber < pageIndexes.length; pageNumber++) {
                int sourceIndex = pageIndexes[pageNumber];
                if (sourceIndex < 0 || sourceIndex >= note.pages.size()) {
                    throw new IOException("Selected page is unavailable");
                }
                Notebook.Page page = note.pages.get(sourceIndex);
                RectF box = bounds(page, drawing);
                float zoom = Math.min(1, 1600f / Math.max(box.width(), box.height()));
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(Math.max(1, Math.round(box.width() * zoom)),
                        Math.max(1, Math.round(box.height() * zoom)), pageNumber + 1).create();
                PdfDocument.Page destination = pdf.startPage(info);
                try {
                    if (bitmap) {
                        int width = Math.max(1, Math.round(box.width() * zoom));
                        int height = Math.max(1, Math.round(box.height() * zoom));
                        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                        try {
                            render(new Canvas(image), drawing, page, box, zoom, tape);
                            destination.getCanvas().drawBitmap(image, 0, 0, null);
                        } finally {
                            image.recycle();
                        }
                    } else {
                        render(destination.getCanvas(), drawing, page, box, zoom, tape);
                    }
                } finally {
                    pdf.finishPage(destination);
                }
            }
            pdf.writeTo(output);
        } finally {
            pdf.close();
        }
    }

    private void render(Canvas canvas, Drawing drawing, Notebook.Page page, RectF box, float zoom, boolean tape)
            throws IOException {
        canvas.scale(zoom, zoom);
        canvas.translate(-box.left, -box.top);
        try {
            drawing.page(canvas, page, box, (id, index) -> {
                try {
                    return bitmap(id, index);
                } catch (IOException error) {
                    throw new MediaFailure(error);
                }
            }, tape);
        } catch (MediaFailure error) {
            throw (IOException) error.getCause();
        }
    }

    private RectF bounds(Notebook.Page page, Drawing drawing) {
        RectF bounds = new RectF(0, 0, page.width, page.height);
        if (page.infinite) {
            for (Notebook.Layer layer : page.layers) {
                if (!layer.visible) continue;
                for (Notebook.Mark mark : layer.marks) bounds.union(drawing.bounds(mark));
            }
            bounds.inset(-24, -24);
        }
        return bounds;
    }

    private void writeArchive(OutputStream destination, Notebook note) throws IOException, JSONException {
        try (ZipOutputStream zip = new ZipOutputStream(destination)) {
            zip.putNextEntry(new ZipEntry("notebook.json"));
            zip.write(note.encode().toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (String asset : references(note)) {
                zip.putNextEntry(new ZipEntry("media/" + asset));
                try (InputStream input = Files.newInputStream(library.asset(asset).toPath())) {
                    transfer(input, zip, MAX_FILE);
                }
                zip.closeEntry();
            }
        }
    }

    private Notebook importArchive(Uri uri) throws IOException, JSONException {
        HashMap<String, String> ids = new HashMap<>();
        ArrayList<File> copied = new ArrayList<>();
        boolean success = false;
        try (ZipInputStream zip = new ZipInputStream(input(uri))) {
            Notebook note = null;
            long remaining = MAX_ARCHIVE;
            ZipEntry entry;
            int count = 0;
            while ((entry = zip.getNextEntry()) != null) {
                if (++count > 501 || entry.isDirectory()) throw new IOException("Invalid GalaxyNote archive");
                String key = entry.getName();
                if (key.equals("notebook.json") && note == null) {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    remaining -= transfer(zip, bytes, Math.min(remaining, 32L * 1024 * 1024));
                    note = Notebook.decode(new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8)));
                } else if (key.matches("media/[a-f0-9-]{36}\\.(image|pdf|m4a)")) {
                    String oldId = key.substring(6);
                    String newId = Notebook.id() + oldId.substring(oldId.lastIndexOf('.'));
                    if (ids.put(oldId, newId) != null) throw new IOException("Duplicate archive media");
                    File file = library.asset(newId);
                    copied.add(file);
                    try (OutputStream output = new FileOutputStream(file)) {
                        remaining -= transfer(zip, output, Math.min(remaining, MAX_FILE));
                    }
                } else {
                    throw new IOException("Unknown archive entry");
                }
                zip.closeEntry();
            }
            if (note == null || !ids.keySet().equals(references(note))) throw new IOException("Incomplete archive");
            for (Notebook.Page page : note.pages) {
                if (!page.background.isEmpty()) page.background = ids.get(page.background);
                for (Notebook.Layer layer : page.layers) {
                    for (Notebook.Mark mark : layer.marks) {
                        if (mark.kind.equals("image")) mark.value = ids.get(mark.value);
                    }
                }
            }
            for (int i = 0; i < note.recordings.size(); i++) {
                Notebook.Recording clip = note.recordings.get(i);
                note.recordings.set(i, new Notebook.Recording(ids.get(clip.asset()), clip.title(), clip.page()));
            }
            note.id = Notebook.id();
            note.trashed = false;
            note.modified = System.currentTimeMillis();
            success = true;
            return note;
        } finally {
            if (!success) for (File file : copied) Files.deleteIfExists(file.toPath());
        }
    }

    private Set<String> references(Notebook note) {
        Set<String> assets = new LinkedHashSet<>();
        for (Notebook.Page page : note.pages) {
            if (!page.background.isEmpty()) assets.add(page.background);
            for (Notebook.Layer layer : page.layers) {
                for (Notebook.Mark mark : layer.marks) {
                    if (mark.kind.equals("image")) assets.add(mark.value);
                }
            }
        }
        for (Notebook.Recording recording : note.recordings) assets.add(recording.asset());
        return assets;
    }

    private InputStream input(Uri uri) throws IOException {
        InputStream stream = resolver.openInputStream(uri);
        if (stream == null) throw new IOException("Unable to open source document");
        return stream;
    }

    private static long transfer(InputStream input, OutputStream output, long limit) throws IOException {
        long total = 0;
        byte[] buffer = new byte[32768];
        int read;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > limit) throw new IOException("File exceeds the import size limit");
            output.write(buffer, 0, read);
        }
        return total;
    }

    private static final class MediaFailure extends RuntimeException {
        MediaFailure(IOException cause) {
            super(cause);
        }
    }
}
