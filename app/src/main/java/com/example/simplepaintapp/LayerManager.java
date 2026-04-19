package com.example.simplepaintapp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Manages bitmap-backed paint layers.
 */
public class LayerManager {

    public static class Layer {
        String name;
        Bitmap bitmap;
        Canvas canvas;
        boolean visible = true;

        Layer(String name, int width, int height) {
            this.name = name;
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            canvas = new Canvas(bitmap);
        }
    }

    public static class LayerInfo {
        public final String name;
        public final boolean visible;

        LayerInfo(String name, boolean visible) {
            this.name = name;
            this.visible = visible;
        }
    }

    private final List<Layer> layers = new ArrayList<>();
    private int activeLayerIndex = 0;
    private int width;
    private int height;

    public void initialize(int width, int height) {
        this.width = width;
        this.height = height;

        if (layers.isEmpty()) {
            layers.add(new Layer("Layer 1", width, height));
            activeLayerIndex = 0;
            return;
        }

        for (Layer layer : layers) {
            Bitmap resized = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(resized);
            c.drawBitmap(layer.bitmap, 0f, 0f, null);
            layer.bitmap = resized;
            layer.canvas = c;
        }
    }

    public int addLayer(String name) {
        if (width <= 0 || height <= 0) {
            width = Math.max(1, width);
            height = Math.max(1, height);
        }
        layers.add(new Layer(name, width, height));
        activeLayerIndex = layers.size() - 1;
        return activeLayerIndex;
    }

    public boolean deleteActiveLayer() {
        if (layers.size() <= 1) {
            return false;
        }
        layers.remove(activeLayerIndex);
        if (activeLayerIndex >= layers.size()) {
            activeLayerIndex = layers.size() - 1;
        }
        return true;
    }

    public void clearAll() {
        for (Layer layer : layers) {
            layer.bitmap.eraseColor(Color.TRANSPARENT);
        }
    }

    public void clearActiveLayer() {
        getActiveLayer().bitmap.eraseColor(Color.TRANSPARENT);
    }

    public Layer getActiveLayer() {
        return layers.get(activeLayerIndex);
    }

    public int getActiveLayerIndex() {
        return activeLayerIndex;
    }

    public void setActiveLayerIndex(int index) {
        if (index >= 0 && index < layers.size()) {
            activeLayerIndex = index;
        }
    }

    public void setLayerVisibility(int index, boolean visible) {
        if (index >= 0 && index < layers.size()) {
            layers.get(index).visible = visible;
        }
    }

    public boolean isLayerVisible(int index) {
        if (index >= 0 && index < layers.size()) {
            return layers.get(index).visible;
        }
        return true;
    }

    public int getLayerCount() {
        return layers.size();
    }

    public List<LayerInfo> getLayerInfos() {
        List<LayerInfo> info = new ArrayList<>();
        for (Layer layer : layers) {
            info.add(new LayerInfo(layer.name, layer.visible));
        }
        return Collections.unmodifiableList(info);
    }

    public void renderVisibleLayers(Canvas canvas) {
        for (Layer layer : layers) {
            if (layer.visible) {
                canvas.drawBitmap(layer.bitmap, 0f, 0f, null);
            }
        }
    }

    public Bitmap getCompositeBitmapWithWhiteBackground() {
        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(output);
        c.drawColor(Color.WHITE);
        renderVisibleLayers(c);
        return output;
    }

    public Bitmap snapshotLayer(int layerIndex) {
        if (layerIndex < 0 || layerIndex >= layers.size()) {
            return null;
        }
        return layers.get(layerIndex).bitmap.copy(Bitmap.Config.ARGB_8888, true);
    }

    public void restoreLayer(int layerIndex, Bitmap snapshot) {
        if (layerIndex < 0 || layerIndex >= layers.size() || snapshot == null) {
            return;
        }
        Layer layer = layers.get(layerIndex);
        if (snapshot.getWidth() != width || snapshot.getHeight() != height) {
            Bitmap resized = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(resized);
            canvas.drawBitmap(snapshot, 0f, 0f, null);
            layer.bitmap = resized;
            layer.canvas = canvas;
            return;
        }

        layer.bitmap = snapshot.copy(Bitmap.Config.ARGB_8888, true);
        layer.canvas = new Canvas(layer.bitmap);
    }
}
