package io.github.nanawwa.galaxynote;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.UUID;

final class Notebook {
    static final int[] COVERS = {0xff4195b9, 0xff6f9f89, 0xffb68594, 0xff8075ab, 0xffdbad67, 0xff53667e};
    String id = id();
    String title;
    String folder = "";
    String tags = "";
    String kind = "note";
    int cover = COVERS[0];
    int openedPage;
    long created = System.currentTimeMillis();
    long modified = System.currentTimeMillis();
    boolean favorite;
    boolean trashed;
    boolean locked;
    final ArrayList<Page> pages = new ArrayList<>();
    final ArrayList<Recording> recordings = new ArrayList<>();

    Notebook(String title) {
        this.title = title;
    }

    static String id() {
        return UUID.randomUUID().toString();
    }

    JSONObject encode() throws JSONException {
        JSONArray encodedPages = new JSONArray();
        for (Page page : pages) encodedPages.put(page.encode());
        JSONArray encodedRecordings = new JSONArray();
        for (Recording recording : recordings) {
            encodedRecordings.put(new JSONObject().put("asset", recording.asset)
                    .put("title", recording.title).put("page", recording.page));
        }
        return new JSONObject().put("id", id).put("title", title).put("folder", folder).put("tags", tags)
                .put("kind", kind).put("cover", cover).put("openedPage", openedPage)
                .put("created", created).put("modified", modified)
                .put("favorite", favorite).put("trashed", trashed).put("locked", locked)
                .put("pages", encodedPages)
                .put("recordings", encodedRecordings);
    }

    static Notebook decode(JSONObject data) throws JSONException {
        Notebook note = new Notebook(data.getString("title"));
        note.id = data.getString("id");
        note.folder = data.optString("folder");
        note.tags = data.optString("tags");
        note.kind = data.optString("kind", "note");
        note.cover = data.optInt("cover", COVERS[0]);
        note.openedPage = data.optInt("openedPage");
        note.modified = data.optLong("modified");
        if (note.modified <= 0) note.modified = System.currentTimeMillis();
        note.created = data.optLong("created", note.modified);
        if (note.created <= 0) note.created = note.modified;
        note.favorite = data.optBoolean("favorite");
        note.trashed = data.optBoolean("trashed");
        note.locked = data.optBoolean("locked");
        JSONArray pages = data.getJSONArray("pages");
        for (int i = 0; i < pages.length(); i++) note.pages.add(Page.decode(pages.getJSONObject(i)));
        if (note.pages.isEmpty()) note.pages.add(new Page());
        if ("note".equals(note.kind) && !note.pages.get(0).background.isEmpty()) {
            note.kind = note.pages.get(0).pdfPage >= 0 ? "pdf" : "image";
        }
        JSONArray recordings = data.optJSONArray("recordings");
        if (recordings != null) {
            for (int i = 0; i < recordings.length(); i++) {
                JSONObject recording = recordings.getJSONObject(i);
                note.recordings.add(new Recording(recording.getString("asset"), recording.getString("title"),
                        recording.optInt("page")));
            }
        }
        note.openedPage = Math.max(0, Math.min(note.openedPage, note.pages.size() - 1));
        return note;
    }

    Notebook duplicate() {
        Notebook copy = new Notebook(title + " 副本");
        copy.folder = folder;
        copy.tags = tags;
        copy.kind = kind;
        copy.cover = cover;
        copy.created = System.currentTimeMillis();
        copy.modified = copy.created;
        for (Page page : pages) copy.pages.add(page.copy());
        for (Recording recording : recordings) {
            copy.recordings.add(new Recording(recording.asset(), recording.title(), recording.page()));
        }
        return copy;
    }

    record Recording(String asset, String title, int page) {}

    static final class Page {
        String title = "";
        String paper = "dot";
        String background = "";
        int pdfPage = -1;
        int color = 0xfffffefa;
        int width = 900;
        int height = 1200;
        boolean infinite;
        boolean bookmarked;
        final ArrayList<Layer> layers = new ArrayList<>();

        Page() {
            layers.add(new Layer("1"));
        }

        Page copy() {
            Page copy = new Page();
            copy.title = title;
            copy.paper = paper;
            copy.background = background;
            copy.pdfPage = pdfPage;
            copy.color = color;
            copy.width = width;
            copy.height = height;
            copy.infinite = infinite;
            copy.bookmarked = bookmarked;
            copy.layers.clear();
            for (Layer layer : layers) copy.layers.add(layer.copy());
            return copy;
        }

        JSONObject encode() throws JSONException {
            JSONArray encoded = new JSONArray();
            for (Layer layer : layers) encoded.put(layer.encode());
            return new JSONObject().put("title", title).put("paper", paper).put("color", color)
                    .put("width", width).put("height", height).put("infinite", infinite)
                    .put("bookmarked", bookmarked).put("layers", encoded).put("background", background)
                    .put("pdfPage", pdfPage);
        }

        static Page decode(JSONObject data) throws JSONException {
            Page page = new Page();
            page.title = data.optString("title");
            page.paper = data.optString("paper", "dot");
            page.color = data.optInt("color", page.color);
            page.width = Math.max(64, Math.min(8192, data.optInt("width", page.width)));
            page.height = Math.max(64, Math.min(8192, data.optInt("height", page.height)));
            page.infinite = data.optBoolean("infinite");
            page.bookmarked = data.optBoolean("bookmarked");
            page.background = data.optString("background");
            page.pdfPage = data.optInt("pdfPage", -1);
            JSONArray layers = data.getJSONArray("layers");
            page.layers.clear();
            for (int i = 0; i < layers.length(); i++) page.layers.add(Layer.decode(layers.getJSONObject(i)));
            if (page.layers.isEmpty()) page.layers.add(new Layer("1"));
            return page;
        }
    }

    static final class Layer {
        String name;
        boolean visible = true;
        boolean locked;
        final ArrayList<Mark> marks = new ArrayList<>();

        Layer(String name) {
            this.name = name;
        }

        JSONObject encode() throws JSONException {
            JSONArray encoded = new JSONArray();
            for (Mark mark : marks) encoded.put(mark.encode());
            return new JSONObject().put("name", name).put("visible", visible).put("locked", locked)
                    .put("marks", encoded);
        }

        static Layer decode(JSONObject data) throws JSONException {
            Layer layer = new Layer(data.getString("name"));
            layer.visible = data.optBoolean("visible", true);
            layer.locked = data.optBoolean("locked");
            JSONArray marks = data.getJSONArray("marks");
            for (int i = 0; i < marks.length(); i++) layer.marks.add(Mark.decode(marks.getJSONObject(i)));
            return layer;
        }

        Layer copy() {
            Layer copy = new Layer(name);
            copy.visible = visible;
            copy.locked = locked;
            for (Mark mark : marks) copy.marks.add(mark.copy());
            return copy;
        }
    }

    record Sample(float x, float y, float pressure) {
        Sample moved(float dx, float dy) {
            return new Sample(x + dx, y + dy, pressure);
        }
    }

    static final class Mark {
        String kind;
        final int color;
        final float size;
        String value = "";
        final ArrayList<Sample> points = new ArrayList<>();

        Mark(String kind, int color, float size) {
            this.kind = kind;
            this.color = color;
            this.size = size;
        }

        Mark copy() {
            Mark copy = new Mark(kind, color, size);
            copy.value = value;
            copy.points.addAll(points);
            return copy;
        }

        void move(float dx, float dy) {
            for (int i = 0; i < points.size(); i++) points.set(i, points.get(i).moved(dx, dy));
        }

        JSONObject encode() throws JSONException {
            JSONArray coordinates = new JSONArray();
            for (Sample p : points) coordinates.put(p.x()).put(p.y()).put(p.pressure());
            return new JSONObject().put("kind", kind).put("color", color).put("size", size)
                    .put("value", value).put("points", coordinates);
        }

        static Mark decode(JSONObject data) throws JSONException {
            Mark mark = new Mark(data.getString("kind"), data.getInt("color"),
                    (float) Math.max(0.25, Math.min(512, data.getDouble("size"))));
            mark.value = data.optString("value");
            JSONArray points = data.getJSONArray("points");
            for (int i = 0; i + 2 < points.length(); i += 3) {
                mark.points.add(new Sample((float) points.getDouble(i), (float) points.getDouble(i + 1),
                        (float) points.getDouble(i + 2)));
            }
            return mark;
        }
    }
}
