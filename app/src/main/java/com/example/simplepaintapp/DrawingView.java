
package com.example.simplepaintapp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Custom drawing canvas with layers, brushes, replay, undo/redo, smart shapes, and zoom/pan.
 */
public class DrawingView extends View {

    public enum Tool {
        BRUSH,
        ERASER,
        RECTANGLE,
        CIRCLE,
        LINE,
        TEXT,
        SMART_SHAPE,
        COLOR_PICKER
    }

    public interface DrawingListener {
        void onColorPicked(int color);
        void onLayersChanged();
        void onReplayFinished();
    }

    private static class UndoRedoAction {
        int layerIndex;
        Bitmap before;
        Bitmap after;

        UndoRedoAction(int layerIndex, Bitmap before, Bitmap after) {
            this.layerIndex = layerIndex;
            this.before = before;
            this.after = after;
        }
    }

    private enum ReplayType {
        PATH,
        SHAPE,
        TEXT,
        SPRAY,
        IMPORT
    }

    private static class ReplayOperation {
        ReplayType type;
        int layerIndex;
        Tool tool;
        BrushManager.BrushType brushType;
        int color;
        float size;
        List<PointF> points = new ArrayList<>();
        String text;
        float x;
        float y;
        Bitmap importBitmap;
    }

    private static class ShapeResult {
        Tool shapeTool;
        RectF rect;
        PointF start;
        PointF end;
    }

    private final LayerManager layerManager = new LayerManager();
    private final BrushManager brushManager = new BrushManager();
    private final ArrayDeque<UndoRedoAction> undoStack = new ArrayDeque<>();
    private final ArrayDeque<UndoRedoAction> redoStack = new ArrayDeque<>();
    private final List<ReplayOperation> replayOperations = new ArrayList<>();
    private final List<PointF> snapAnchors = new ArrayList<>();
    private final Handler replayHandler = new Handler(Looper.getMainLooper());

    private final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();

    private Tool currentTool = Tool.BRUSH;
    private BrushManager.BrushType brushType = BrushManager.BrushType.NORMAL;
    private int currentColor = Color.BLACK;
    private float brushSize = 16f;
    private float eraserSize = 28f;
    private String textValue = "Text";

    private Path previewPath;
    private final List<PointF> currentPoints = new ArrayList<>();
    private final List<PointF> currentSprayPoints = new ArrayList<>();

    private float startX;
    private float startY;
    private float endX;
    private float endY;
    private boolean drawingShape;

    private float guideX = Float.NaN;
    private float guideY = Float.NaN;

    private float scaleFactor = 1f;
    private float translateX = 0f;
    private float translateY = 0f;
    private float lastFocusX;
    private float lastFocusY;

    private boolean gridEnabled;
    private boolean snapEnabled = true;
    private boolean replaying;

    private UndoRedoAction pendingAction;
    private DrawingListener drawingListener;

    private final ScaleGestureDetector scaleDetector;

    public DrawingView(Context context) {
        super(context);
        scaleDetector = createScaleDetector(context);
        initPaints();
    }

    public DrawingView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        scaleDetector = createScaleDetector(context);
        initPaints();
    }

    public DrawingView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        scaleDetector = createScaleDetector(context);
        initPaints();
    }

    private ScaleGestureDetector createScaleDetector(Context context) {
        return new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float oldScale = scaleFactor;
                scaleFactor *= detector.getScaleFactor();
                scaleFactor = Math.max(0.5f, Math.min(scaleFactor, 5f));

                float focusX = detector.getFocusX();
                float focusY = detector.getFocusY();

                translateX = focusX - (focusX - translateX) * (scaleFactor / oldScale);
                translateY = focusY - (focusY - translateY) * (scaleFactor / oldScale);
                invalidate();
                return true;
            }
        });
    }

    private void initPaints() {
        setLayerType(LAYER_TYPE_SOFTWARE, null);

        guidePaint.setColor(Color.parseColor("#66AEEBFF"));
        guidePaint.setStyle(Paint.Style.STROKE);
        guidePaint.setStrokeWidth(2f);

        gridPaint.setColor(Color.parseColor("#223A5478"));
        gridPaint.setStrokeWidth(1f);
    }

    public void setDrawingListener(DrawingListener drawingListener) {
        this.drawingListener = drawingListener;
    }

    public void setTool(Tool tool) {
        currentTool = tool;
        previewPath = null;
        drawingShape = false;
        invalidate();
    }

    public Tool getCurrentTool() {
        return currentTool;
    }

    public void setBrushType(BrushManager.BrushType brushType) {
        this.brushType = brushType;
    }

    public void setBrushSize(float brushSize) {
        this.brushSize = brushSize;
    }

    public void setEraserSize(float eraserSize) {
        this.eraserSize = eraserSize;
    }

    public float getBrushSize() {
        return brushSize;
    }

    public float getEraserSize() {
        return eraserSize;
    }

    public void setDrawColor(int color) {
        currentColor = color;
    }

    public int getCurrentColor() {
        return currentColor;
    }

    public void setTextValue(String textValue) {
        if (textValue != null && !textValue.trim().isEmpty()) {
            this.textValue = textValue.trim();
        }
    }

    public void setGridEnabled(boolean gridEnabled) {
        this.gridEnabled = gridEnabled;
        invalidate();
    }

    public boolean isGridEnabled() {
        return gridEnabled;
    }

    public void setSnapEnabled(boolean snapEnabled) {
        this.snapEnabled = snapEnabled;
    }

    public boolean isSnapEnabled() {
        return snapEnabled;
    }

    public void resetZoomAndPan() {
        scaleFactor = 1f;
        translateX = 0f;
        translateY = 0f;
        invalidate();
    }

    public Bitmap exportCompositeBitmap() {
        return layerManager.getCompositeBitmapWithWhiteBackground();
    }

    public void importBitmap(Bitmap bitmap) {
        if (bitmap == null || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }

        beginAction();
        Canvas canvas = layerManager.getActiveLayer().canvas;
        RectF target = new RectF(0f, 0f, getWidth(), getHeight());
        canvas.drawBitmap(bitmap, null, target, null);
        endAction();

        ReplayOperation op = new ReplayOperation();
        op.type = ReplayType.IMPORT;
        op.layerIndex = layerManager.getActiveLayerIndex();
        op.importBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true);
        replayOperations.add(op);

        invalidate();
    }

    public void clearCanvas() {
        beginAction();
        layerManager.clearAll();
        endAction();
        replayOperations.clear();
        snapAnchors.clear();
        invalidate();
    }

    public boolean undo() {
        if (undoStack.isEmpty()) {
            return false;
        }
        UndoRedoAction action = undoStack.pop();
        layerManager.restoreLayer(action.layerIndex, action.before);
        redoStack.push(action);
        invalidate();
        return true;
    }

    public boolean redo() {
        if (redoStack.isEmpty()) {
            return false;
        }
        UndoRedoAction action = redoStack.pop();
        layerManager.restoreLayer(action.layerIndex, action.after);
        undoStack.push(action);
        invalidate();
        return true;
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public void addLayer() {
        int nextIndex = layerManager.getLayerCount() + 1;
        layerManager.addLayer(String.format(Locale.US, "Layer %d", nextIndex));
        notifyLayersChanged();
        invalidate();
    }

    public boolean deleteActiveLayer() {
        boolean removed = layerManager.deleteActiveLayer();
        if (removed) {
            notifyLayersChanged();
            invalidate();
        }
        return removed;
    }

    public void setLayerVisibility(int index, boolean visible) {
        layerManager.setLayerVisibility(index, visible);
        notifyLayersChanged();
        invalidate();
    }

    public void setActiveLayer(int index) {
        layerManager.setActiveLayerIndex(index);
        notifyLayersChanged();
        invalidate();
    }

    public int getActiveLayerIndex() {
        return layerManager.getActiveLayerIndex();
    }

    public List<LayerManager.LayerInfo> getLayerInfos() {
        return layerManager.getLayerInfos();
    }

    public void replayDrawing() {
        if (replayOperations.isEmpty() || replaying) {
            return;
        }

        replaying = true;
        layerManager.clearAll();
        int maxLayer = 0;
        for (ReplayOperation op : replayOperations) {
            maxLayer = Math.max(maxLayer, op.layerIndex);
        }
        while (layerManager.getLayerCount() <= maxLayer) {
            addLayer();
        }
        for (int i = 0; i < layerManager.getLayerCount(); i++) {
            layerManager.setLayerVisibility(i, true);
        }

        final int[] index = {0};
        replayHandler.post(new Runnable() {
            @Override
            public void run() {
                if (index[0] >= replayOperations.size()) {
                    replaying = false;
                    if (drawingListener != null) {
                        drawingListener.onReplayFinished();
                    }
                    invalidate();
                    return;
                }
                applyReplayOperation(replayOperations.get(index[0]));
                index[0]++;
                invalidate();
                replayHandler.postDelayed(this, 70L);
            }
        });
    }

    private void applyReplayOperation(ReplayOperation op) {
        if (op.layerIndex >= layerManager.getLayerCount()) {
            return;
        }
        layerManager.setActiveLayerIndex(op.layerIndex);
        Canvas targetCanvas = layerManager.getActiveLayer().canvas;

        if (op.type == ReplayType.IMPORT && op.importBitmap != null) {
            targetCanvas.drawBitmap(op.importBitmap, null, new RectF(0f, 0f, getWidth(), getHeight()), null);
            return;
        }

        if (op.type == ReplayType.TEXT) {
            Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            textPaint.setColor(op.color);
            textPaint.setTextSize(Math.max(28f, op.size * 2.2f));
            textPaint.setStyle(Paint.Style.FILL);
            targetCanvas.drawText(op.text, op.x, op.y, textPaint);
            return;
        }

        if (op.type == ReplayType.SHAPE && op.points.size() >= 2) {
            PointF a = op.points.get(0);
            PointF b = op.points.get(1);
            drawShapeOnCanvas(targetCanvas, op.tool, a.x, a.y, b.x, b.y, op.color, op.size);
            return;
        }

        if (op.type == ReplayType.SPRAY) {
            Paint sprayPaint = brushManager.createSprayPaint(op.color, op.size);
            for (PointF p : op.points) {
                targetCanvas.drawPoint(p.x, p.y, sprayPaint);
            }
            return;
        }

        if (op.type == ReplayType.PATH && op.points.size() > 1) {
            if (op.tool == Tool.ERASER) {
                Paint eraser = brushManager.createEraserPaint(op.size);
                Path path = buildSmoothPath(op.points);
                targetCanvas.drawPath(path, eraser);
                return;
            }

            Path path = buildSmoothPath(op.points);
            if (op.brushType == BrushManager.BrushType.NEON) {
                Paint glow = brushManager.createNeonGlowPaint(op.color, op.size);
                Paint core = brushManager.createNeonCorePaint(op.color, op.size);
                targetCanvas.drawPath(path, glow);
                targetCanvas.drawPath(path, core);
                return;
            }

            Paint stroke = brushManager.createStrokePaint(op.color, op.size);
            targetCanvas.drawPath(path, stroke);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            layerManager.initialize(w, h);
            notifyLayersChanged();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.WHITE);

        canvas.save();
        canvas.translate(translateX, translateY);
        canvas.scale(scaleFactor, scaleFactor);

        if (gridEnabled) {
            drawGrid(canvas);
        }

        layerManager.renderVisibleLayers(canvas);
        drawPreview(canvas);
        drawGuides(canvas);

        canvas.restore();
    }

    private void drawGrid(Canvas canvas) {
        float step = 60f;
        float width = getWidth();
        float height = getHeight();
        for (float x = 0; x <= width; x += step) {
            canvas.drawLine(x, 0f, x, height, gridPaint);
        }
        for (float y = 0; y <= height; y += step) {
            canvas.drawLine(0f, y, width, y, gridPaint);
        }
    }

    private void drawPreview(Canvas canvas) {
        if (previewPath != null && (currentTool == Tool.BRUSH || currentTool == Tool.ERASER || currentTool == Tool.SMART_SHAPE)) {
            if (currentTool == Tool.ERASER) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(Color.parseColor("#55FFFFFF"));
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(eraserSize);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeCap(Paint.Cap.ROUND);
                canvas.drawPath(previewPath, p);
            } else if (brushType == BrushManager.BrushType.NEON && currentTool != Tool.SMART_SHAPE) {
                canvas.drawPath(previewPath, brushManager.createNeonGlowPaint(currentColor, brushSize));
                canvas.drawPath(previewPath, brushManager.createNeonCorePaint(currentColor, brushSize));
            } else {
                canvas.drawPath(previewPath, brushManager.createStrokePaint(currentColor, brushSize));
            }
        }

        if (drawingShape && (currentTool == Tool.RECTANGLE || currentTool == Tool.CIRCLE || currentTool == Tool.LINE)) {
            drawShapeOnCanvas(canvas, currentTool, startX, startY, endX, endY, currentColor, brushSize);
        }
    }

    private void drawGuides(Canvas canvas) {
        if (!Float.isNaN(guideX)) {
            canvas.drawLine(guideX, 0f, guideX, getHeight(), guidePaint);
        }
        if (!Float.isNaN(guideY)) {
            canvas.drawLine(0f, guideY, getWidth(), guideY, guidePaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (replaying) {
            return true;
        }

        scaleDetector.onTouchEvent(event);

        if (event.getPointerCount() > 1) {
            handleTwoFingerPan(event);
            return true;
        }

        float x = toCanvasX(event.getX());
        float y = toCanvasY(event.getY());

        switch (currentTool) {
            case BRUSH:
            case ERASER:
            case SMART_SHAPE:
                handlePathTouch(event, x, y);
                return true;
            case RECTANGLE:
            case CIRCLE:
            case LINE:
                handleShapeTouch(event, x, y);
                return true;
            case TEXT:
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    placeText(x, y);
                    return true;
                }
                break;
            case COLOR_PICKER:
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    pickColorAt(x, y);
                    return true;
                }
                break;
            default:
                break;
        }

        return super.onTouchEvent(event);
    }

    private void handleTwoFingerPan(MotionEvent event) {
        float focusX = (event.getX(0) + event.getX(1)) / 2f;
        float focusY = (event.getY(0) + event.getY(1)) / 2f;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_DOWN:
                lastFocusX = focusX;
                lastFocusY = focusY;
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = focusX - lastFocusX;
                float dy = focusY - lastFocusY;
                translateX += dx;
                translateY += dy;
                lastFocusX = focusX;
                lastFocusY = focusY;
                invalidate();
                break;
            default:
                break;
        }
    }

    private void handlePathTouch(MotionEvent event, float x, float y) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                beginAction();
                previewPath = new Path();
                previewPath.moveTo(x, y);
                currentPoints.clear();
                currentSprayPoints.clear();
                currentPoints.add(new PointF(x, y));
                startX = x;
                startY = y;
                break;

            case MotionEvent.ACTION_MOVE:
                if (currentTool == Tool.BRUSH && brushType == BrushManager.BrushType.SPRAY) {
                    sprayAt(x, y);
                } else if (previewPath != null) {
                    PointF prev = currentPoints.get(currentPoints.size() - 1);
                    float mx = (prev.x + x) / 2f;
                    float my = (prev.y + y) / 2f;
                    previewPath.quadTo(prev.x, prev.y, mx, my);
                    currentPoints.add(new PointF(x, y));
                }
                invalidate();
                break;

            case MotionEvent.ACTION_UP:
                commitPathOrSmartShape();
                previewPath = null;
                currentPoints.clear();
                currentSprayPoints.clear();
                invalidate();
                break;
            default:
                break;
        }
    }

    private void commitPathOrSmartShape() {
        Canvas canvas = layerManager.getActiveLayer().canvas;

        if (currentTool == Tool.SMART_SHAPE) {
            ShapeResult result = recognizeShape(currentPoints);
            if (result != null) {
                if (result.shapeTool == Tool.RECTANGLE || result.shapeTool == Tool.CIRCLE) {
                    drawShapeOnCanvas(canvas, result.shapeTool,
                            result.rect.left, result.rect.top, result.rect.right, result.rect.bottom,
                            currentColor, brushSize);
                    registerShapeReplay(result.shapeTool,
                            result.rect.left, result.rect.top, result.rect.right, result.rect.bottom,
                            currentColor, brushSize);
                    registerSnapAnchors(result.rect.left, result.rect.top, result.rect.right, result.rect.bottom);
                } else {
                    drawShapeOnCanvas(canvas, Tool.LINE,
                            result.start.x, result.start.y, result.end.x, result.end.y,
                            currentColor, brushSize);
                    registerShapeReplay(Tool.LINE,
                            result.start.x, result.start.y, result.end.x, result.end.y,
                            currentColor, brushSize);
                    registerSnapAnchors(result.start.x, result.start.y, result.end.x, result.end.y);
                }
                endAction();
                return;
            }
            // If not recognized, fall back to normal path drawing.
        }

        if (currentTool == Tool.ERASER) {
            if (previewPath != null) {
                canvas.drawPath(previewPath, brushManager.createEraserPaint(eraserSize));
                registerPathReplay(Tool.ERASER, BrushManager.BrushType.NORMAL, Color.TRANSPARENT, eraserSize, currentPoints);
            }
            endAction();
            return;
        }

        if (currentTool == Tool.BRUSH && brushType == BrushManager.BrushType.SPRAY) {
            Paint sprayPaint = brushManager.createSprayPaint(currentColor, brushSize);
            for (PointF point : currentSprayPoints) {
                canvas.drawPoint(point.x, point.y, sprayPaint);
            }
            registerSprayReplay(currentColor, brushSize, currentSprayPoints);
            endAction();
            return;
        }

        if (previewPath != null) {
            if (brushType == BrushManager.BrushType.NEON) {
                canvas.drawPath(previewPath, brushManager.createNeonGlowPaint(currentColor, brushSize));
                canvas.drawPath(previewPath, brushManager.createNeonCorePaint(currentColor, brushSize));
            } else {
                canvas.drawPath(previewPath, brushManager.createStrokePaint(currentColor, brushSize));
            }
            registerPathReplay(Tool.BRUSH, brushType, currentColor, brushSize, currentPoints);
        }

        endAction();
    }

    private void sprayAt(float x, float y) {
        float radius = Math.max(12f, brushSize * 1.2f);
        int density = (int) Math.max(18, brushSize * 2.5f);
        for (int i = 0; i < density; i++) {
            float angle = random.nextFloat() * 360f;
            float dist = random.nextFloat() * radius;
            float px = (float) (x + Math.cos(Math.toRadians(angle)) * dist);
            float py = (float) (y + Math.sin(Math.toRadians(angle)) * dist);
            currentSprayPoints.add(new PointF(px, py));
        }
        currentPoints.add(new PointF(x, y));
    }

    private void handleShapeTouch(MotionEvent event, float x, float y) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                beginAction();
                PointF start = applySnap(x, y);
                startX = start.x;
                startY = start.y;
                endX = startX;
                endY = startY;
                drawingShape = true;
                break;
            case MotionEvent.ACTION_MOVE:
                PointF snap = applySnap(x, y);
                endX = snap.x;
                endY = snap.y;
                invalidate();
                break;
            case MotionEvent.ACTION_UP:
                PointF finalSnap = applySnap(x, y);
                endX = finalSnap.x;
                endY = finalSnap.y;
                drawShapeOnCanvas(layerManager.getActiveLayer().canvas, currentTool,
                        startX, startY, endX, endY, currentColor, brushSize);
                registerShapeReplay(currentTool, startX, startY, endX, endY, currentColor, brushSize);
                registerSnapAnchors(startX, startY, endX, endY);
                drawingShape = false;
                clearGuides();
                endAction();
                invalidate();
                break;
            default:
                break;
        }
    }

    private void drawShapeOnCanvas(Canvas canvas, Tool shapeTool, float sx, float sy, float ex, float ey,
                                   int color, float size) {
        Paint paint = brushManager.createStrokePaint(color, size);
        if (shapeTool == Tool.RECTANGLE) {
            canvas.drawRect(Math.min(sx, ex), Math.min(sy, ey), Math.max(sx, ex), Math.max(sy, ey), paint);
            return;
        }
        if (shapeTool == Tool.CIRCLE) {
            float cx = (sx + ex) / 2f;
            float cy = (sy + ey) / 2f;
            float radius = (float) Math.hypot(ex - sx, ey - sy) / 2f;
            canvas.drawCircle(cx, cy, radius, paint);
            return;
        }
        if (shapeTool == Tool.LINE) {
            canvas.drawLine(sx, sy, ex, ey, paint);
        }
    }

    private void placeText(float x, float y) {
        beginAction();
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(currentColor);
        textPaint.setTextSize(Math.max(28f, brushSize * 2.2f));
        textPaint.setStyle(Paint.Style.FILL);
        layerManager.getActiveLayer().canvas.drawText(textValue, x, y, textPaint);

        ReplayOperation op = new ReplayOperation();
        op.type = ReplayType.TEXT;
        op.layerIndex = layerManager.getActiveLayerIndex();
        op.color = currentColor;
        op.size = brushSize;
        op.text = textValue;
        op.x = x;
        op.y = y;
        replayOperations.add(op);

        endAction();
        invalidate();
    }

    private void pickColorAt(float x, float y) {
        Bitmap merged = layerManager.getCompositeBitmapWithWhiteBackground();
        int px = Math.max(0, Math.min((int) x, merged.getWidth() - 1));
        int py = Math.max(0, Math.min((int) y, merged.getHeight() - 1));
        int picked = merged.getPixel(px, py);
        currentColor = picked;
        if (drawingListener != null) {
            drawingListener.onColorPicked(picked);
        }
    }

    private void beginAction() {
        int index = layerManager.getActiveLayerIndex();
        pendingAction = new UndoRedoAction(index, layerManager.snapshotLayer(index), null);
    }

    private void endAction() {
        if (pendingAction == null) {
            return;
        }
        pendingAction.after = layerManager.snapshotLayer(pendingAction.layerIndex);
        undoStack.push(pendingAction);
        redoStack.clear();
        pendingAction = null;
    }

    private Path buildSmoothPath(List<PointF> points) {
        Path path = new Path();
        if (points.isEmpty()) {
            return path;
        }
        path.moveTo(points.get(0).x, points.get(0).y);
        for (int i = 1; i < points.size(); i++) {
            PointF prev = points.get(i - 1);
            PointF current = points.get(i);
            float mx = (prev.x + current.x) / 2f;
            float my = (prev.y + current.y) / 2f;
            path.quadTo(prev.x, prev.y, mx, my);
        }
        return path;
    }

    private ShapeResult recognizeShape(List<PointF> points) {
        if (points == null || points.size() < 8) {
            return null;
        }

        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (PointF p : points) {
            minX = Math.min(minX, p.x);
            minY = Math.min(minY, p.y);
            maxX = Math.max(maxX, p.x);
            maxY = Math.max(maxY, p.y);
        }
        float width = maxX - minX;
        float height = maxY - minY;

        PointF start = points.get(0);
        PointF end = points.get(points.size() - 1);
        float directDist = distance(start, end);
        float diag = (float) Math.hypot(width, height);

        if (isLineLike(points, diag)) {
            ShapeResult line = new ShapeResult();
            line.shapeTool = Tool.LINE;
            line.start = start;
            line.end = end;
            return line;
        }

        boolean looksClosed = directDist < Math.max(20f, diag * 0.22f);
        if (!looksClosed) {
            return null;
        }

        float ratio = width / Math.max(1f, height);
        if (ratio > 0.72f && ratio < 1.28f && isCircleLike(points, minX, minY, maxX, maxY)) {
            ShapeResult circle = new ShapeResult();
            circle.shapeTool = Tool.CIRCLE;
            circle.rect = new RectF(minX, minY, maxX, maxY);
            return circle;
        }

        ShapeResult rectangle = new ShapeResult();
        rectangle.shapeTool = Tool.RECTANGLE;
        rectangle.rect = new RectF(minX, minY, maxX, maxY);
        return rectangle;
    }

    private boolean isLineLike(List<PointF> points, float diag) {
        if (points.size() < 3) {
            return true;
        }
        PointF a = points.get(0);
        PointF b = points.get(points.size() - 1);
        float maxDistance = 0f;
        for (PointF p : points) {
            float d = distanceToLine(p, a, b);
            maxDistance = Math.max(maxDistance, d);
        }
        return maxDistance < Math.max(16f, diag * 0.08f);
    }

    private boolean isCircleLike(List<PointF> points, float minX, float minY, float maxX, float maxY) {
        float cx = (minX + maxX) / 2f;
        float cy = (minY + maxY) / 2f;
        float avgRadius = 0f;
        for (PointF p : points) {
            avgRadius += distance(p, new PointF(cx, cy));
        }
        avgRadius /= points.size();

        float variance = 0f;
        for (PointF p : points) {
            float d = distance(p, new PointF(cx, cy));
            variance += Math.abs(d - avgRadius);
        }
        variance /= points.size();
        return variance < avgRadius * 0.28f;
    }

    private float distance(PointF a, PointF b) {
        return (float) Math.hypot(a.x - b.x, a.y - b.y);
    }

    private float distanceToLine(PointF p, PointF a, PointF b) {
        float dx = b.x - a.x;
        float dy = b.y - a.y;
        if (dx == 0f && dy == 0f) {
            return distance(p, a);
        }
        return Math.abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / (float) Math.hypot(dx, dy);
    }

    private PointF applySnap(float x, float y) {
        if (!snapEnabled) {
            clearGuides();
            return new PointF(x, y);
        }

        float threshold = 20f / scaleFactor;
        float snappedX = x;
        float snappedY = y;
        guideX = Float.NaN;
        guideY = Float.NaN;

        float centerX = getWidth() / 2f;
        float centerY = getHeight() / 2f;

        if (Math.abs(x - centerX) < threshold) {
            snappedX = centerX;
            guideX = centerX;
        }
        if (Math.abs(y - centerY) < threshold) {
            snappedY = centerY;
            guideY = centerY;
        }

        for (PointF anchor : snapAnchors) {
            if (Math.abs(x - anchor.x) < threshold) {
                snappedX = anchor.x;
                guideX = anchor.x;
            }
            if (Math.abs(y - anchor.y) < threshold) {
                snappedY = anchor.y;
                guideY = anchor.y;
            }
        }

        return new PointF(snappedX, snappedY);
    }

    private void clearGuides() {
        guideX = Float.NaN;
        guideY = Float.NaN;
    }

    private void registerSnapAnchors(float sx, float sy, float ex, float ey) {
        snapAnchors.add(new PointF(sx, sy));
        snapAnchors.add(new PointF(ex, ey));
        snapAnchors.add(new PointF((sx + ex) / 2f, (sy + ey) / 2f));
        if (snapAnchors.size() > 80) {
            snapAnchors.subList(0, 20).clear();
        }
    }

    private void registerPathReplay(Tool tool, BrushManager.BrushType brushType, int color, float size, List<PointF> points) {
        ReplayOperation op = new ReplayOperation();
        op.type = ReplayType.PATH;
        op.layerIndex = layerManager.getActiveLayerIndex();
        op.tool = tool;
        op.brushType = brushType;
        op.color = color;
        op.size = size;
        for (PointF p : points) {
            op.points.add(new PointF(p.x, p.y));
        }
        replayOperations.add(op);
    }

    private void registerSprayReplay(int color, float size, List<PointF> points) {
        ReplayOperation op = new ReplayOperation();
        op.type = ReplayType.SPRAY;
        op.layerIndex = layerManager.getActiveLayerIndex();
        op.color = color;
        op.size = size;
        for (PointF p : points) {
            op.points.add(new PointF(p.x, p.y));
        }
        replayOperations.add(op);
    }

    private void registerShapeReplay(Tool tool, float sx, float sy, float ex, float ey, int color, float size) {
        ReplayOperation op = new ReplayOperation();
        op.type = ReplayType.SHAPE;
        op.layerIndex = layerManager.getActiveLayerIndex();
        op.tool = tool;
        op.color = color;
        op.size = size;
        op.points.add(new PointF(sx, sy));
        op.points.add(new PointF(ex, ey));
        replayOperations.add(op);
    }

    private float toCanvasX(float x) {
        return (x - translateX) / scaleFactor;
    }

    private float toCanvasY(float y) {
        return (y - translateY) / scaleFactor;
    }

    private void notifyLayersChanged() {
        if (drawingListener != null) {
            drawingListener.onLayersChanged();
        }
    }
}
