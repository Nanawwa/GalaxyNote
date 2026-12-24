package io.github.nanawwa.galaxynote;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.List;

import io.github.nanawwa.galaxynote.Notebook.Mark;
import io.github.nanawwa.galaxynote.Notebook.Page;
import io.github.nanawwa.galaxynote.Notebook.Sample;

final class Drawing {
    static final String[] PAPERS = {
            "blank", "dot", "ruled_narrow", "ruled_wide", "grid_small", "grid_medium",
            "ruled", "grid", "cornell", "music", "isometric", "daily"
    };
    static final int[] PAPER_COLORS = {0xfffffefa, 0xfff8efdb, 0xffe7f0e9, 0xffe8f1fa, 0xfff6e8ee, 0xff272c33};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();

    interface Bitmaps {
        Bitmap get(String asset, int page);
    }

    void page(Canvas canvas, Page page, RectF region, Bitmaps images, boolean showTape) {
        int saved = canvas.save();
        canvas.clipRect(region);
        paper(canvas, page, region);
        if (!page.background.isEmpty()) {
            Bitmap background = images.get(page.background, page.pdfPage);
            if (background != null) canvas.drawBitmap(background, null, new RectF(0, 0, page.width, page.height), paint);
        }
        for (Notebook.Layer layer : page.layers) {
            if (!layer.visible) continue;
            for (Mark mark : layer.marks) {
                if (!showTape && mark.kind.equals("tape")) continue;
                if (RectF.intersects(region, bounds(mark))) mark(canvas, mark, images);
            }
        }
        canvas.restoreToCount(saved);
    }

    private void paper(Canvas canvas, Page page, RectF area) {
        paint.setColor(page.color);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRect(area, paint);
        if (page.paper.equals("blank")) return;
        paint.setColor(Color.red(page.color) < 96 ? 0xff4e5966 : 0xffcad2d8);
        paint.setStrokeWidth(0.9f);
        float grid = switch (page.paper) {
            case "ruled_narrow" -> 24;
            case "ruled_wide" -> 44;
            case "grid_small" -> 18;
            case "grid_medium" -> 28;
            case "ruled", "cornell" -> 32;
            default -> 24;
        };
        float x0 = (float) Math.floor(area.left / grid) * grid;
        float y0 = (float) Math.floor(area.top / grid) * grid;
        switch (page.paper) {
            case "dot" -> {
                for (float x = x0; x <= area.right; x += grid) {
                    for (float y = y0; y <= area.bottom; y += grid) canvas.drawCircle(x, y, 1.3f, paint);
                }
            }
            case "grid", "grid_small", "grid_medium" -> {
                for (float x = x0; x <= area.right; x += grid) canvas.drawLine(x, area.top, x, area.bottom, paint);
                lines(canvas, area, y0, grid);
            }
            case "isometric" -> {
                lines(canvas, area, y0, grid);
                float shift = area.height() / 1.732f;
                for (float x = x0 - shift; x < area.right + shift; x += grid * 2) {
                    canvas.drawLine(x, area.top, x + shift, area.bottom, paint);
                    canvas.drawLine(x, area.top, x - shift, area.bottom, paint);
                }
            }
            case "music" -> {
                for (float y = (float) Math.floor(area.top / 116) * 116; y < area.bottom; y += 116) {
                    for (int line = 0; line < 5; line++) {
                        canvas.drawLine(area.left + 28, y + 12 * line + 32, area.right - 28, y + 12 * line + 32, paint);
                    }
                }
            }
            case "cornell", "daily" -> {
                lines(canvas, area, y0, grid);
                paint.setColor(0xff72a1b6);
                paint.setStrokeWidth(2);
                float column = page.width * (page.paper.equals("cornell") ? .26f : .54f);
                canvas.drawLine(column, 76, column, page.height - 130, paint);
                canvas.drawLine(area.left, 76, area.right, 76, paint);
                canvas.drawLine(area.left, page.height - 130, area.right, page.height - 130, paint);
            }
            default -> lines(canvas, area, y0, grid);
        }
    }

    private void lines(Canvas canvas, RectF area, float y0, float step) {
        for (float y = y0; y <= area.bottom; y += step) canvas.drawLine(area.left, y, area.right, y, paint);
    }

    void mark(Canvas canvas, Mark mark, Bitmaps images) {
        if (mark.points.isEmpty()) return;
        List<Sample> points = mark.points;
        Sample start = points.get(0);
        Sample end = points.get(points.size() - 1);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(mark.color);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(mark.size);

        switch (mark.kind) {
            case "image" -> {
                Bitmap image = images.get(mark.value, -1);
                if (image != null) canvas.drawBitmap(image, null, box(start, end), paint);
            }
            case "text", "sticker", "link" -> {
                paint.setTextSize(mark.size);
                paint.setUnderlineText(mark.kind.equals("link"));
                float y = start.y() + mark.size;
                for (String row : mark.value.split("\\n", -1)) {
                    canvas.drawText(row, start.x(), y, paint);
                    y += mark.size * 1.25f;
                }
                paint.setUnderlineText(false);
            }
            case "line", "arrow", "rect", "oval", "triangle", "table" -> {
                paint.setStyle(Paint.Style.STROKE);
                RectF rect = box(start, end);
                switch (mark.kind) {
                    case "rect" -> canvas.drawRect(rect, paint);
                    case "oval" -> canvas.drawOval(rect, paint);
                    case "triangle" -> {
                        path.reset();
                        path.moveTo(rect.centerX(), rect.top);
                        path.lineTo(rect.right, rect.bottom);
                        path.lineTo(rect.left, rect.bottom);
                        path.close();
                        canvas.drawPath(path, paint);
                    }
                    case "table" -> {
                        canvas.drawRect(rect, paint);
                        for (int index = 1; index < 3; index++) {
                            float x = rect.left + rect.width() * index / 3;
                            float y = rect.top + rect.height() * index / 3;
                            canvas.drawLine(x, rect.top, x, rect.bottom, paint);
                            canvas.drawLine(rect.left, y, rect.right, y, paint);
                        }
                    }
                    default -> {
                        canvas.drawLine(start.x(), start.y(), end.x(), end.y(), paint);
                        if (mark.kind.equals("arrow")) arrow(canvas, start, end, Math.max(14, mark.size * 3));
                    }
                }
            }
            case "tape" -> {
                paint.setAlpha(mark.value.equals("revealed") ? 48 : 255);
                canvas.drawRoundRect(box(start, end), 4, 4, paint);
            }
            default -> ink(canvas, mark);
        }
    }

    private void ink(Canvas canvas, Mark mark) {
        boolean translucent = mark.kind.equals("marker") || mark.kind.equals("pencil") || mark.kind.equals("laser");
        int saved = translucent ? canvas.saveLayerAlpha(bounds(mark),
                mark.kind.equals("marker") ? 88 : mark.kind.equals("pencil") ? 145 : 205) : -1;
        Sample before = mark.points.get(0);
        paint.setColor(mark.color | 0xff000000);
        canvas.drawCircle(before.x(), before.y(), width(mark, before) * .5f, paint);
        for (int i = 1; i < mark.points.size(); i++) {
            Sample p = mark.points.get(i);
            paint.setStrokeWidth((width(mark, before) + width(mark, p)) * .5f);
            canvas.drawLine(before.x(), before.y(), p.x(), p.y(), paint);
            before = p;
        }
        if (saved >= 0) canvas.restoreToCount(saved);
    }

    private float width(Mark mark, Sample sample) {
        float pressure = Math.max(0, Math.min(sample.pressure(), 1));
        return mark.size * switch (mark.kind) {
            case "fountain" -> .22f + .96f * pressure;
            case "brush" -> .15f + 1.55f * pressure;
            case "pencil" -> .45f + .7f * pressure;
            case "calligraphy" -> .35f + 1.05f * pressure;
            default -> 1;
        };
    }

    boolean includes(Mark mark, float x, float y, float radius) {
        if (mark.points.isEmpty()) return false;
        RectF bounds = bounds(mark);
        bounds.inset(-radius, -radius);
        if (!bounds.contains(x, y)) return false;
        if (!isInk(mark)) return true;
        Sample prior = mark.points.get(0);
        for (Sample p : mark.points) {
            if (distance(x, y, prior, p) <= radius + mark.size / 2) return true;
            prior = p;
        }
        return false;
    }

    static boolean isInk(Mark mark) {
        return switch (mark.kind) {
            case "pen", "fountain", "pencil", "brush", "calligraphy", "marker" -> true;
            default -> false;
        };
    }

    static float distance(float x, float y, Sample a, Sample b) {
        float dx = b.x() - a.x();
        float dy = b.y() - a.y();
        float length = dx * dx + dy * dy;
        float t = length == 0 ? 0 : Math.max(0, Math.min(1, ((x - a.x()) * dx + (y - a.y()) * dy) / length));
        return (float) Math.hypot(a.x() + t * dx - x, a.y() + t * dy - y);
    }

    RectF bounds(Mark mark) {
        if (mark.points.isEmpty()) return new RectF();
        Sample first = mark.points.get(0);
        RectF rect = new RectF(first.x(), first.y(), first.x(), first.y());
        for (Sample point : mark.points) rect.union(point.x(), point.y(), point.x() + .01f, point.y() + .01f);
        if (mark.kind.equals("text") || mark.kind.equals("sticker") || mark.kind.equals("link")) {
            paint.setTextSize(mark.size);
            String[] rows = mark.value.split("\\n", -1);
            for (String row : rows) rect.right = Math.max(rect.right, first.x() + paint.measureText(row));
            rect.bottom = first.y() + rows.length * mark.size * 1.25f;
        }
        float margin = Math.max(2, mark.size * (mark.kind.equals("arrow") ? 3 : 1));
        rect.inset(-margin, -margin);
        return rect;
    }

    static RectF box(Sample a, Sample b) {
        return new RectF(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.max(a.x(), b.x()), Math.max(a.y(), b.y()));
    }

    private void arrow(Canvas canvas, Sample a, Sample b, float size) {
        double direction = Math.atan2(a.y() - b.y(), a.x() - b.x());
        for (double angle : new double[]{direction - .55, direction + .55}) {
            canvas.drawLine(b.x(), b.y(), b.x() + size * (float) Math.cos(angle),
                    b.y() + size * (float) Math.sin(angle), paint);
        }
    }
}
