package io.github.nanawwa.galaxynote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

import io.github.nanawwa.galaxynote.Notebook.Layer;
import io.github.nanawwa.galaxynote.Notebook.Mark;
import io.github.nanawwa.galaxynote.Notebook.Page;
import io.github.nanawwa.galaxynote.Notebook.Sample;

final class Board extends View {
    interface Events {
        void focused(Board board);
        void changed();
        void selectionChanged();
        void openLink(String target);
        void layerUnavailable();
    }

    private final Drawing drawing = new Drawing();
    private final Paint overlay = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect clip = new Rect();
    private final RectF region = new RectF();
    private final Events events;
    private final Drawing.Bitmaps images;
    private final ArrayDeque<Edit> undo = new ArrayDeque<>();
    private final ArrayDeque<Edit> redo = new ArrayDeque<>();
    private final ArrayList<Mark> selection = new ArrayList<>();
    private final ArrayList<Sample> fence = new ArrayList<>();
    private Layer editedLayer;
    private ArrayList<Mark> before;
    private Layer activeLayer;
    private Mark active;
    private Mark laser;
    private Page page;
    private float scale = 1;
    private float zoom = 1;
    private float offsetX;
    private float offsetY;
    private float previousSpan;
    private float previousX;
    private float previousY;
    private float moveX;
    private float moveY;
    private boolean transforming;
    private boolean movingSelection;
    private boolean panning;
    private int pointerId = -1;
    private boolean penPointer;
    private Sample eraserAnchor;
    private Sample down;
    String tool = "fountain";
    String shape = "rect";
    int ink = 0xff202630;
    float width = 4;
    boolean penOnly;
    boolean locked;
    int canvasColor = 0xffe9edf0;

    Board(Context context, Events events, Drawing.Bitmaps images) {
        super(context);
        this.events = events;
        this.images = images;
        setFocusable(true);
        setContentDescription("Drawing canvas");
    }

    void setPage(Page page) {
        cancelGesture();
        this.page = page;
        activeLayer = page.layers.get(page.layers.size() - 1);
        undo.clear();
        redo.clear();
        selection.clear();
        laser = null;
        fit();
    }

    void setCanvasColor(int color) {
        canvasColor = color;
        invalidate();
    }

    Layer layer() {
        return activeLayer;
    }

    void selectLayer(Layer layer) {
        cancelGesture();
        activeLayer = layer;
        clearSelection();
    }

    void setTool(String tool) {
        cancelGesture();
        this.tool = tool;
        clearSelection();
        invalidate();
    }

    void fit() {
        zoom = 1;
        offsetX = 0;
        offsetY = 0;
        layoutCamera();
        invalidate();
    }

    void changeZoom(float multiplier) {
        zoomAt(multiplier, getWidth() * .5f, getHeight() * .5f);
        invalidate();
    }

    boolean hasSelection() {
        return !selection.isEmpty();
    }

    boolean canUndo() {
        return !undo.isEmpty();
    }

    boolean canRedo() {
        return !redo.isEmpty();
    }

    void undo() {
        apply(undo, redo, false);
    }

    void redo() {
        apply(redo, undo, true);
    }

    private void apply(ArrayDeque<Edit> source, ArrayDeque<Edit> target, boolean forward) {
        if (source.isEmpty()) return;
        Edit edit = source.pop();
        edit.layer.marks.clear();
        edit.layer.marks.addAll(forward ? edit.after : edit.before);
        target.push(edit);
        clearSelection();
        events.changed();
        invalidate();
    }

    void clearHistory() {
        undo.clear();
        redo.clear();
        clearSelection();
    }

    void clearSelection() {
        if (selection.isEmpty()) return;
        selection.clear();
        events.selectionChanged();
        invalidate();
    }

    void editSelection(boolean duplicate) {
        if (!available() || selection.isEmpty()) return;
        startEdit();
        if (duplicate) {
            for (Mark mark : selection) {
                Mark copy = mark.copy();
                copy.move(26, 26);
                activeLayer.marks.add(copy);
            }
        } else {
            activeLayer.marks.removeAll(selection);
        }
        clearSelection();
        finishEdit();
    }

    void clearLayer() {
        if (!available() || activeLayer.marks.isEmpty()) return;
        startEdit();
        activeLayer.marks.clear();
        clearSelection();
        finishEdit();
    }

    void insert(String kind, String value, int color, float size, float ratio) {
        if (!available()) return;
        float x = (getWidth() * .5f - offsetX) / scale;
        float y = (getHeight() * .5f - offsetY) / scale;
        Mark mark = new Mark(kind, color, size);
        mark.value = value;
        float elementWidth = kind.equals("image") ? Math.min(page.width * .66f, 460) : 220;
        float elementHeight = kind.equals("tape") ? 40 : elementWidth / Math.max(.1f, ratio);
        mark.points.add(new Sample(x - elementWidth * .5f, y - (kind.equals("image") ? elementHeight * .5f : 20), 1));
        if (kind.equals("image") || kind.equals("tape")) {
            mark.points.add(new Sample(x + elementWidth * .5f, kind.equals("image") ? y + elementHeight * .5f : y + 20, 1));
        }
        startEdit();
        activeLayer.marks.add(mark);
        finishEdit();
    }

    private boolean available() {
        if (page != null && !locked && activeLayer.visible && !activeLayer.locked) return true;
        events.layerUnavailable();
        return false;
    }

    private void startEdit() {
        if (before != null) return;
        editedLayer = activeLayer;
        before = new ArrayList<>(activeLayer.marks);
    }

    private void finishEdit() {
        if (before == null) return;
        if (!before.equals(editedLayer.marks)) {
            undo.push(new Edit(editedLayer, before, new ArrayList<>(editedLayer.marks)));
            if (undo.size() > 40) undo.removeLast();
            redo.clear();
            events.changed();
        }
        before = null;
        editedLayer = null;
        invalidate();
    }

    private void cancelGesture() {
        if (before != null) {
            editedLayer.marks.clear();
            editedLayer.marks.addAll(before);
            before = null;
            editedLayer = null;
        }
        pointerId = -1;
        transforming = false;
        resetPreview();
    }

    private void resetPreview() {
        active = null;
        eraserAnchor = null;
        down = null;
        fence.clear();
        movingSelection = false;
        panning = false;
        moveX = 0;
        moveY = 0;
        invalidate();
    }

    private record Edit(Layer layer, ArrayList<Mark> before, ArrayList<Mark> after) {}

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        layoutCamera();
    }

    private float fitScale() {
        if (page == null || getWidth() == 0 || getHeight() == 0) return 1;
        return Math.max(.035f, Math.min((getWidth() - 24f) / page.width, (getHeight() - 24f) / page.height));
    }

    private void layoutCamera() {
        if (page == null) return;
        scale = fitScale() * zoom;
        offsetX = (getWidth() - page.width * scale) * .5f;
        offsetY = (getHeight() - page.height * scale) * .5f;
    }

    private void zoomAt(float factor, float x, float y) {
        float worldX = (x - offsetX) / scale;
        float worldY = (y - offsetY) / scale;
        zoom = Math.max(.24f, Math.min(12, zoom * factor));
        scale = fitScale() * zoom;
        offsetX = x - worldX * scale;
        offsetY = y - worldY * scale;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(canvasColor);
        if (page == null) return;
        canvas.getClipBounds(clip);
        region.set((clip.left - offsetX) / scale, (clip.top - offsetY) / scale,
                (clip.right - offsetX) / scale, (clip.bottom - offsetY) / scale);
        if (!page.infinite && !region.intersect(0, 0, page.width, page.height)) return;
        int frame = canvas.save();
        canvas.translate(offsetX, offsetY);
        canvas.scale(scale, scale);
        drawing.page(canvas, page, region, images, true);
        canvas.clipRect(region);
        if (laser != null) drawing.mark(canvas, laser, images);
        if (active != null) drawing.mark(canvas, active, images);
        overlay.setStyle(Paint.Style.STROKE);
        overlay.setStrokeWidth(1.6f / scale);
        overlay.setColor(0xff238bbf);
        overlay.setPathEffect(new DashPathEffect(new float[]{5 / scale, 4 / scale}, 0));
        if (!fence.isEmpty()) {
            if (tool.equals("selectRect")) {
                canvas.drawRect(Drawing.box(fence.get(0), fence.get(fence.size() - 1)), overlay);
            } else {
                Path path = new Path();
                path.moveTo(fence.get(0).x(), fence.get(0).y());
                for (Sample p : fence) path.lineTo(p.x(), p.y());
                canvas.drawPath(path, overlay);
            }
        }
        if (!selection.isEmpty()) {
            RectF bounds = selectedBounds();
            bounds.offset(moveX, moveY);
            canvas.drawRoundRect(bounds, 5 / scale, 5 / scale, overlay);
            if (movingSelection) {
                int preview = canvas.save();
                canvas.translate(moveX, moveY);
                for (Mark mark : selection) drawing.mark(canvas, mark, images);
                canvas.restoreToCount(preview);
            }
        }
        canvas.restoreToCount(frame);
    }

    private RectF selectedBounds() {
        RectF bounds = new RectF();
        for (Mark mark : selection) bounds.union(drawing.bounds(mark));
        bounds.inset(-5 / scale, -5 / scale);
        return bounds;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (page == null) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL) {
            cancelGesture();
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            events.focused(this);
            pointerId = event.getPointerId(0);
            penPointer = event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
                    || event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER;
            panning = tool.equals("hand") || (penOnly && !penPointer);
            previousX = event.getX();
            previousY = event.getY();
            if (!panning) begin(sample(event, 0, -1), event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
                    || (event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0);
            return true;
        }
        if (!penPointer && event.getPointerCount() > 1) {
            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                cancelGesture();
                transforming = true;
                updateTransform(event, false);
            } else if (action == MotionEvent.ACTION_MOVE && transforming) {
                updateTransform(event, true);
            } else if (action == MotionEvent.ACTION_POINTER_UP) {
                transforming = false;
            }
            return true;
        }
        int index = event.findPointerIndex(pointerId);
        if (index < 0) return true;
        if (action == MotionEvent.ACTION_MOVE) {
            if (panning) {
                offsetX += event.getX(index) - previousX;
                offsetY += event.getY(index) - previousY;
                previousX = event.getX(index);
                previousY = event.getY(index);
            } else {
                for (int h = 0; h < event.getHistorySize(); h++) update(sample(event, index, h));
                update(sample(event, index, -1));
            }
            invalidate();
        }
        if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)
                && event.getActionIndex() == index) {
            if ((event.getFlags() & MotionEvent.FLAG_CANCELED) != 0) {
                cancelGesture();
            } else if (!panning) {
                end(sample(event, index, -1));
            }
            pointerId = -1;
            if (action == MotionEvent.ACTION_UP) performClick();
        }
        return true;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private Sample sample(MotionEvent event, int pointer, int history) {
        float x = history < 0 ? event.getX(pointer) : event.getHistoricalX(pointer, history);
        float y = history < 0 ? event.getY(pointer) : event.getHistoricalY(pointer, history);
        float pressure = history < 0 ? event.getPressure(pointer) : event.getHistoricalPressure(pointer, history);
        return new Sample((x - offsetX) / scale, (y - offsetY) / scale, penPointer ? pressure : .66f);
    }

    private void updateTransform(MotionEvent event, boolean apply) {
        float x = (event.getX(0) + event.getX(1)) * .5f;
        float y = (event.getY(0) + event.getY(1)) * .5f;
        float span = (float) Math.hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1));
        if (apply && previousSpan > 0 && span > 0) {
            zoomAt(span / previousSpan, previousX, previousY);
            offsetX += x - previousX;
            offsetY += y - previousY;
            invalidate();
        }
        previousSpan = span;
        previousX = x;
        previousY = y;
    }

    private void begin(Sample point, boolean barrelErase) {
        if (tool.equals("read")) {
            down = point;
            return;
        }
        if (!available()) return;
        if (!page.infinite && (point.x() < 0 || point.y() < 0 || point.x() > page.width || point.y() > page.height)) return;
        down = point;
        if (barrelErase || tool.equals("erase") || tool.equals("partial")) {
            startEdit();
            eraserAnchor = point;
            erase(point);
        } else if (tool.equals("select") || tool.equals("selectRect")) {
            movingSelection = !selection.isEmpty() && selectedBounds().contains(point.x(), point.y());
            if (!movingSelection) {
                clearSelection();
                fence.add(point);
            }
        } else {
            String kind = tool.equals("shape") ? shape : tool;
            int color = tool.equals("laser") ? 0xffec374f : ink;
            active = new Mark(kind, color, width);
            active.points.add(point);
        }
        invalidate();
    }

    private void update(Sample point) {
        if (movingSelection) {
            moveX = point.x() - down.x();
            moveY = point.y() - down.y();
        } else if (!fence.isEmpty()) {
            fence.add(point);
        } else if (eraserAnchor != null) {
            float travel = (float) Math.hypot(point.x() - eraserAnchor.x(), point.y() - eraserAnchor.y());
            int steps = Math.max(1, Math.min(80, (int) Math.ceil(travel / Math.max(2, width))));
            Sample start = eraserAnchor;
            for (int i = 1; i <= steps; i++) {
                float t = (float) i / steps;
                erase(new Sample(start.x() + (point.x() - start.x()) * t, start.y() + (point.y() - start.y()) * t, 1));
            }
            eraserAnchor = point;
        } else if (active != null) {
            if (tool.equals("shape") && active.points.size() > 1) active.points.set(1, point);
            else active.points.add(point);
        }
    }

    private void end(Sample point) {
        update(point);
        if (movingSelection && (moveX != 0 || moveY != 0)) {
            startEdit();
            for (Mark mark : selection) {
                Mark moved = mark.copy();
                moved.move(moveX, moveY);
                int position = activeLayer.marks.indexOf(mark);
                if (position >= 0) activeLayer.marks.set(position, moved);
            }
            clearSelection();
        } else if (!fence.isEmpty()) {
            select(point);
        } else if (active != null) {
            if (active.kind.equals("laser")) {
                laser = active;
                Mark displayed = laser;
                postDelayed(() -> {
                    if (laser == displayed) {
                        laser = null;
                        invalidate();
                    }
                }, 1100);
            } else {
                startEdit();
                activeLayer.marks.add(active);
            }
        } else if (down != null && tool.equals("read") && Drawing.distance(point.x(), point.y(), down, down) < 16 / scale) {
            activate(point);
        }
        finishEdit();
        resetPreview();
    }

    private void activate(Sample point) {
        for (int l = page.layers.size() - 1; l >= 0; l--) {
            Layer layer = page.layers.get(l);
            if (!layer.visible) continue;
            for (int i = layer.marks.size() - 1; i >= 0; i--) {
                Mark mark = layer.marks.get(i);
                if (!drawing.includes(mark, point.x(), point.y(), 0)) continue;
                if (mark.kind.equals("link")) {
                    events.openLink(mark.value);
                    return;
                }
                if (mark.kind.equals("tape") && !locked && !layer.locked) {
                    editedLayer = layer;
                    before = new ArrayList<>(layer.marks);
                    Mark revealed = mark.copy();
                    revealed.value = mark.value.equals("revealed") ? "" : "revealed";
                    layer.marks.set(i, revealed);
                    return;
                }
            }
        }
    }

    private void select(Sample endpoint) {
        RectF box = Drawing.box(fence.get(0), endpoint);
        for (int i = activeLayer.marks.size() - 1; i >= 0; i--) {
            Mark mark = activeLayer.marks.get(i);
            if (box.width() < 9 / scale && box.height() < 9 / scale) {
                if (drawing.includes(mark, endpoint.x(), endpoint.y(), 10 / scale)) {
                    selection.add(mark);
                    break;
                }
                continue;
            }
            RectF bounds = drawing.bounds(mark);
            if (inside(bounds.centerX(), bounds.centerY(), box)) {
                selection.add(mark);
                continue;
            }
            for (Sample p : mark.points) {
                if (inside(p.x(), p.y(), box)) {
                    selection.add(mark);
                    break;
                }
            }
        }
        events.selectionChanged();
    }

    private boolean inside(float x, float y, RectF box) {
        if (tool.equals("selectRect")) return box.contains(x, y);
        boolean inside = false;
        for (int i = 0, j = fence.size() - 1; i < fence.size(); j = i++) {
            Sample a = fence.get(i);
            Sample b = fence.get(j);
            if ((a.y() > y) != (b.y() > y) && x < (b.x() - a.x()) * (y - a.y()) / (b.y() - a.y()) + a.x()) {
                inside = !inside;
            }
        }
        return inside;
    }

    private void erase(Sample point) {
        float radius = Math.max(9, width * 2);
        List<Mark> marks = activeLayer.marks;
        for (int i = marks.size() - 1; i >= 0; i--) {
            Mark mark = marks.get(i);
            if (!drawing.includes(mark, point.x(), point.y(), radius)) continue;
            marks.remove(i);
            if (!tool.equals("partial") || !Drawing.isInk(mark)) continue;
            List<Mark> fragments = new ArrayList<>();
            Mark fragment = null;
            for (Sample p : mark.points) {
                if (Math.hypot(p.x() - point.x(), p.y() - point.y()) <= radius + mark.size * .5f) {
                    fragment = null;
                } else {
                    if (fragment == null) {
                        fragment = new Mark(mark.kind, mark.color, mark.size);
                        fragments.add(fragment);
                    }
                    fragment.points.add(p);
                }
            }
            marks.addAll(i, fragments);
        }
    }
}
