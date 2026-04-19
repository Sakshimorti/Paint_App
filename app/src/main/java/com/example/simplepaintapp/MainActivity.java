package com.example.simplepaintapp;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.appbar.MaterialToolbar;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final int STORAGE_PERMISSION_REQUEST = 1302;
    private static final String PREFS = "simple_paint_prefs";
    private static final String KEY_CUSTOM_PALETTE = "custom_palette";

    private static final String[] TOOL_LABELS = new String[]{
            "Brush",
            "Smart Shape",
            "Rectangle",
            "Circle",
            "Line",
            "Text",
            "Eraser",
            "Color Picker"
    };

    private static final String[] BRUSH_LABELS = new String[]{
            "Normal Brush",
            "Neon Brush",
            "Spray Brush"
    };

    private DrawingView drawingView;
    private ActivityResultLauncher<Intent> openImageLauncher;

    private final List<Integer> customPalette = new ArrayList<>();
    private int selectedColor = Color.BLACK;
    private boolean gridEnabled;
    private boolean snapEnabled = true;

    private PendingAction pendingAction = PendingAction.NONE;

    private enum PendingAction {
        NONE,
        OPEN,
        SAVE_PNG,
        SAVE_JPG
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        setupToolbar();

        drawingView = findViewById(R.id.drawingView);
        drawingView.setDrawingListener(new DrawingView.DrawingListener() {
            @Override
            public void onColorPicked(int color) {
                selectedColor = color;
                drawingView.setDrawColor(color);
                showToast("Sampled color: " + colorToHex(color));
            }

            @Override
            public void onLayersChanged() {
                MaterialToolbar toolbar = findViewById(R.id.topAppBar);
                toolbar.setSubtitle("Layer " + (drawingView.getActiveLayerIndex() + 1));
                TextView layerStatus = findViewById(R.id.tvLayerStatus);
                layerStatus.setText("Layer " + (drawingView.getActiveLayerIndex() + 1));
            }

            @Override
            public void onReplayFinished() {
                showToast("Replay finished");
            }
        });

        drawingView.setDrawColor(selectedColor);
        drawingView.setBrushType(BrushManager.BrushType.NORMAL);
        drawingView.setTool(DrawingView.Tool.BRUSH);

        setupOpenImageLauncher();
        setupQuickActions();
        setupPalette();

        loadCustomPalette();
        renderCustomPalette();
    }

    private void setupQuickActions() {
        findViewById(R.id.btnQuickUndo).setOnClickListener(v -> {
            if (!drawingView.undo()) {
                showToast("Nothing to undo");
            }
        });

        findViewById(R.id.btnQuickRedo).setOnClickListener(v -> {
            if (!drawingView.redo()) {
                showToast("Nothing to redo");
            }
        });

        findViewById(R.id.btnQuickClear).setOnClickListener(v -> {
            drawingView.clearCanvas();
            showToast("Canvas cleared");
        });

        findViewById(R.id.btnQuickReplay).setOnClickListener(v -> drawingView.replayDrawing());
        findViewById(R.id.btnQuickLayers).setOnClickListener(v -> showLayerDialog());
    }

    private void setupToolbar() {
        MaterialToolbar topBar = findViewById(R.id.topAppBar);
        setSupportActionBar(topBar);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.top_app_menu, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem gridItem = menu.findItem(R.id.menu_grid_toggle);
        MenuItem snapItem = menu.findItem(R.id.menu_snap_toggle);
        if (gridItem != null) {
            gridItem.setTitle(gridEnabled ? "Grid: ON" : "Grid: OFF");
        }
        if (snapItem != null) {
            snapItem.setTitle(snapEnabled ? "Snap: ON" : "Snap: OFF");
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();

        if (id == R.id.menu_tool_select) {
            showToolSelectionDialog();
            return true;
        }
        if (id == R.id.menu_brush_type) {
            showBrushTypeDialog();
            return true;
        }
        if (id == R.id.menu_brush_size) {
            showSizeDialog("Brush Size", drawingView.getBrushSize(), 1, 60, value -> drawingView.setBrushSize(value));
            return true;
        }
        if (id == R.id.menu_eraser_size) {
            showSizeDialog("Eraser Size", drawingView.getEraserSize(), 8, 90, value -> drawingView.setEraserSize(value));
            return true;
        }
        if (id == R.id.menu_undo) {
            if (!drawingView.undo()) {
                showToast("Nothing to undo");
            }
            return true;
        }
        if (id == R.id.menu_redo) {
            if (!drawingView.redo()) {
                showToast("Nothing to redo");
            }
            return true;
        }
        if (id == R.id.menu_replay) {
            drawingView.replayDrawing();
            return true;
        }
        if (id == R.id.menu_add_layer) {
            drawingView.addLayer();
            showToast("Layer added");
            return true;
        }
        if (id == R.id.menu_layer_options) {
            showLayerDialog();
            return true;
        }
        if (id == R.id.menu_delete_layer) {
            if (!drawingView.deleteActiveLayer()) {
                showToast("At least one layer is required");
            } else {
                showToast("Layer deleted");
            }
            return true;
        }
        if (id == R.id.menu_grid_toggle) {
            gridEnabled = !gridEnabled;
            drawingView.setGridEnabled(gridEnabled);
            invalidateOptionsMenu();
            return true;
        }
        if (id == R.id.menu_snap_toggle) {
            snapEnabled = !snapEnabled;
            drawingView.setSnapEnabled(snapEnabled);
            invalidateOptionsMenu();
            return true;
        }
        if (id == R.id.menu_text_tool) {
            drawingView.setTool(DrawingView.Tool.TEXT);
            showTextDialog();
            return true;
        }
        if (id == R.id.menu_emoji_tool) {
            showEmojiDialog();
            return true;
        }
        if (id == R.id.menu_color_picker_tool) {
            drawingView.setTool(DrawingView.Tool.COLOR_PICKER);
            showToast("Tap canvas to pick color");
            return true;
        }
        if (id == R.id.menu_hex_color) {
            showHexColorDialog();
            return true;
        }

        if (id == R.id.menu_open) {
            runWithStoragePermission(PendingAction.OPEN);
            return true;
        }
        if (id == R.id.menu_save_png) {
            runWithStoragePermission(PendingAction.SAVE_PNG);
            return true;
        }
        if (id == R.id.menu_save_jpg) {
            runWithStoragePermission(PendingAction.SAVE_JPG);
            return true;
        }
        if (id == R.id.menu_clear) {
            drawingView.clearCanvas();
            showToast("Canvas cleared");
            return true;
        }
        if (id == R.id.menu_reset_view) {
            drawingView.resetZoomAndPan();
            showToast("View reset");
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void showToolSelectionDialog() {
        int selected = toolToIndex(drawingView.getCurrentTool());
        new AlertDialog.Builder(this)
                .setTitle("Select Tool")
                .setSingleChoiceItems(TOOL_LABELS, selected, (dialog, which) -> {})
                .setPositiveButton("Apply", (dialog, which) -> {
                    AlertDialog ad = (AlertDialog) dialog;
                    int choice = ad.getListView().getCheckedItemPosition();
                    applyToolByIndex(choice);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private int toolToIndex(DrawingView.Tool tool) {
        if (tool == DrawingView.Tool.BRUSH) return 0;
        if (tool == DrawingView.Tool.SMART_SHAPE) return 1;
        if (tool == DrawingView.Tool.RECTANGLE) return 2;
        if (tool == DrawingView.Tool.CIRCLE) return 3;
        if (tool == DrawingView.Tool.LINE) return 4;
        if (tool == DrawingView.Tool.TEXT) return 5;
        if (tool == DrawingView.Tool.ERASER) return 6;
        return 7;
    }

    private void applyToolByIndex(int position) {
        switch (position) {
            case 0:
                drawingView.setTool(DrawingView.Tool.BRUSH);
                break;
            case 1:
                drawingView.setTool(DrawingView.Tool.SMART_SHAPE);
                break;
            case 2:
                drawingView.setTool(DrawingView.Tool.RECTANGLE);
                break;
            case 3:
                drawingView.setTool(DrawingView.Tool.CIRCLE);
                break;
            case 4:
                drawingView.setTool(DrawingView.Tool.LINE);
                break;
            case 5:
                drawingView.setTool(DrawingView.Tool.TEXT);
                showTextDialog();
                break;
            case 6:
                drawingView.setTool(DrawingView.Tool.ERASER);
                break;
            case 7:
                drawingView.setTool(DrawingView.Tool.COLOR_PICKER);
                showToast("Tap canvas to pick color");
                break;
            default:
                break;
        }
    }

    private void showBrushTypeDialog() {
        int selected = 0;
        new AlertDialog.Builder(this)
                .setTitle("Brush Type")
                .setSingleChoiceItems(BRUSH_LABELS, selected, (dialog, which) -> {
                })
                .setPositiveButton("Apply", (dialog, which) -> {
                    AlertDialog ad = (AlertDialog) dialog;
                    int choice = ad.getListView().getCheckedItemPosition();
                    if (choice == 1) {
                        drawingView.setBrushType(BrushManager.BrushType.NEON);
                    } else if (choice == 2) {
                        drawingView.setBrushType(BrushManager.BrushType.SPRAY);
                    } else {
                        drawingView.setBrushType(BrushManager.BrushType.NORMAL);
                    }
                    drawingView.setTool(DrawingView.Tool.BRUSH);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private interface SizeValueReceiver {
        void set(float value);
    }

    private void showSizeDialog(String title, float current, int min, int max, SizeValueReceiver receiver) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(8));

        TextView valueText = new TextView(this);
        valueText.setTextColor(Color.parseColor("#D7E3FF"));
        valueText.setText(String.valueOf((int) current));

        SeekBar seekBar = new SeekBar(this);
        seekBar.setMax(max - min);
        seekBar.setProgress(Math.max(0, Math.min(max - min, (int) current - min)));

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                valueText.setText(String.valueOf(progress + min));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        root.addView(valueText);
        root.addView(seekBar);

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(root)
                .setPositiveButton("Apply", (dialog, which) -> receiver.set(seekBar.getProgress() + min))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void setupOpenImageLauncher() {
        openImageLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        return;
                    }
                    Uri imageUri = result.getData().getData();
                    if (imageUri == null) {
                        return;
                    }
                    try {
                        Bitmap bitmap = FileUtils.loadBitmapFromUri(this, imageUri);
                        drawingView.importBitmap(bitmap);
                        showToast("Image imported");
                    } catch (IOException e) {
                        showToast("Failed to open image");
                    }
                }
        );
    }

    private void setupPalette() {
        bindColorButton(R.id.colorBlack, Color.parseColor("#101010"));
        bindColorButton(R.id.colorRed, Color.parseColor("#E53935"));
        bindColorButton(R.id.colorBlue, Color.parseColor("#1E88E5"));
        bindColorButton(R.id.colorGreen, Color.parseColor("#43A047"));
        bindColorButton(R.id.colorYellow, Color.parseColor("#FDD835"));
        bindColorButton(R.id.colorOrange, Color.parseColor("#FB8C00"));

        findViewById(R.id.btnMoreColors).setOnClickListener(v -> showAdvancedColorDialog());
        findViewById(R.id.btnSavePalette).setOnClickListener(v -> saveCurrentColorToPalette());
    }

    private void bindColorButton(int id, int color) {
        View button = findViewById(id);
        button.setOnClickListener(v -> selectColor(color));
    }

    private void selectColor(int color) {
        selectedColor = color;
        drawingView.setDrawColor(color);
        if (drawingView.getCurrentTool() == DrawingView.Tool.ERASER || drawingView.getCurrentTool() == DrawingView.Tool.COLOR_PICKER) {
            drawingView.setTool(DrawingView.Tool.BRUSH);
        }
        showToast("Color: " + colorToHex(color));
    }

    private void showLayerDialog() {
        List<LayerManager.LayerInfo> layers = drawingView.getLayerInfos();
        if (layers.isEmpty()) {
            return;
        }

        int activeIndex = drawingView.getActiveLayerIndex();
        int[] tempSelection = new int[]{activeIndex};

        String[] labels = new String[layers.size()];
        for (int i = 0; i < layers.size(); i++) {
            LayerManager.LayerInfo info = layers.get(i);
            String visibility = info.visible ? "Visible" : "Hidden";
            labels[i] = info.name + " (" + visibility + ")";
        }

        new AlertDialog.Builder(this)
                .setTitle("Layer Manager")
                .setSingleChoiceItems(labels, activeIndex, (dialog, which) -> tempSelection[0] = which)
                .setPositiveButton("Set Active", (dialog, which) -> drawingView.setActiveLayer(tempSelection[0]))
                .setNeutralButton("Toggle Visible", (dialog, which) -> {
                    LayerManager.LayerInfo info = layers.get(tempSelection[0]);
                    drawingView.setLayerVisibility(tempSelection[0], !info.visible);
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showTextDialog() {
        EditText input = new EditText(this);
        input.setHint("Enter text");

        new AlertDialog.Builder(this)
                .setTitle("Text Tool")
                .setView(input)
                .setPositiveButton("Set", (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (!value.isEmpty()) {
                        drawingView.setTextValue(value);
                        showToast("Tap on canvas to place text");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showEmojiDialog() {
        String[] emojis = new String[]{
                "😀", "😎", "😍", "😂", "🥳", "🔥", "⭐", "❤️", "👍", "🎨", "✨", "🤖"
        };

        new AlertDialog.Builder(this)
                .setTitle("Select Emoji")
                .setItems(emojis, (dialog, which) -> {
                    String emoji = emojis[which];
                    drawingView.setTextValue(emoji);
                    drawingView.setTool(DrawingView.Tool.TEXT);
                    showToast("Tap on canvas to place emoji");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showHexColorDialog() {
        EditText input = new EditText(this);
        input.setHint("#RRGGBB");

        new AlertDialog.Builder(this)
                .setTitle("Enter HEX Color")
                .setView(input)
                .setPositiveButton("Apply", (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (!value.startsWith("#")) {
                        value = "#" + value;
                    }
                    try {
                        int color = Color.parseColor(value);
                        selectColor(color);
                    } catch (IllegalArgumentException e) {
                        showToast("Invalid HEX color");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAdvancedColorDialog() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(12), dp(18), dp(4));

        View preview = new View(this);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(56)
        );
        preview.setLayoutParams(previewParams);
        preview.setBackgroundColor(selectedColor);
        root.addView(preview);

        TextView hueLabel = sliderLabel("Hue");
        SeekBar hueBar = new SeekBar(this);
        hueBar.setMax(360);

        TextView satLabel = sliderLabel("Saturation");
        SeekBar saturationBar = new SeekBar(this);
        saturationBar.setMax(100);

        TextView valLabel = sliderLabel("Brightness");
        SeekBar valueBar = new SeekBar(this);
        valueBar.setMax(100);

        root.addView(hueLabel);
        root.addView(hueBar);
        root.addView(satLabel);
        root.addView(saturationBar);
        root.addView(valLabel);
        root.addView(valueBar);

        final float[] hsv = new float[3];
        Color.colorToHSV(selectedColor, hsv);

        hueBar.setProgress((int) hsv[0]);
        saturationBar.setProgress(Math.round(hsv[1] * 100f));
        valueBar.setProgress(Math.round(hsv[2] * 100f));

        Runnable update = () -> {
            int color = Color.HSVToColor(hsv);
            preview.setBackgroundColor(color);
            GradientDrawable satGradient = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{Color.WHITE, Color.HSVToColor(new float[]{hsv[0], 1f, 1f})}
            );
            saturationBar.setProgressDrawable(satGradient);

            GradientDrawable valueGradient = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{Color.BLACK, Color.HSVToColor(new float[]{hsv[0], hsv[1], 1f})}
            );
            valueBar.setProgressDrawable(valueGradient);

            ColorStateList tint = ColorStateList.valueOf(color);
            hueBar.setThumbTintList(tint);
            saturationBar.setThumbTintList(tint);
            valueBar.setThumbTintList(tint);
        };

        hueBar.setOnSeekBarChangeListener(simpleSeekListener(progress -> {
            hsv[0] = progress;
            update.run();
        }));
        saturationBar.setOnSeekBarChangeListener(simpleSeekListener(progress -> {
            hsv[1] = progress / 100f;
            update.run();
        }));
        valueBar.setOnSeekBarChangeListener(simpleSeekListener(progress -> {
            hsv[2] = progress / 100f;
            update.run();
        }));

        update.run();

        new AlertDialog.Builder(this)
                .setTitle("Advanced Color")
                .setView(root)
                .setPositiveButton("Use", (dialog, which) -> selectColor(Color.HSVToColor(hsv)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private interface ProgressReceiver {
        void onChange(int progress);
    }

    private SeekBar.OnSeekBarChangeListener simpleSeekListener(ProgressReceiver receiver) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                receiver.onChange(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
    }

    private TextView sliderLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#D7E3FF"));
        tv.setPadding(0, dp(10), 0, dp(2));
        return tv;
    }

    private void saveCurrentColorToPalette() {
        if (!customPalette.contains(selectedColor)) {
            customPalette.add(selectedColor);
            if (customPalette.size() > 18) {
                customPalette.remove(0);
            }
            persistCustomPalette();
            renderCustomPalette();
        }
        showToast("Color saved to custom palette");
    }

    private void loadCustomPalette() {
        customPalette.clear();
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String csv = prefs.getString(KEY_CUSTOM_PALETTE, "");
        if (csv == null || csv.trim().isEmpty()) {
            return;
        }

        String[] items = csv.split(",");
        for (String item : items) {
            String value = item.trim();
            if (value.isEmpty()) {
                continue;
            }
            try {
                customPalette.add(Color.parseColor(value));
            } catch (Exception ignored) {
            }
        }
    }

    private void persistCustomPalette() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < customPalette.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(colorToHex(customPalette.get(i)));
        }

        getSharedPreferences(PREFS, MODE_PRIVATE)
                .edit()
                .putString(KEY_CUSTOM_PALETTE, sb.toString())
                .apply();
    }

    private void renderCustomPalette() {
        LinearLayout customContainer = findViewById(R.id.customPaletteContainer);
        customContainer.removeAllViews();

        for (int color : customPalette) {
            ImageButton button = new ImageButton(this);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(42), dp(42));
            params.setMarginStart(dp(8));
            button.setLayoutParams(params);
            button.setBackgroundResource(R.drawable.bg_color_swatch);
            button.setBackgroundTintList(ColorStateList.valueOf(color));
            button.setOnClickListener(v -> selectColor(color));
            customContainer.addView(button);
        }
    }

    private void runWithStoragePermission(PendingAction action) {
        if (hasStoragePermission()) {
            executeAction(action);
            return;
        }
        pendingAction = action;
        ActivityCompat.requestPermissions(this, requiredStoragePermissions(), STORAGE_PERMISSION_REQUEST);
    }

    private boolean hasStoragePermission() {
        for (String permission : requiredStoragePermissions()) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private String[] requiredStoragePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return new String[]{Manifest.permission.READ_MEDIA_IMAGES};
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
        }
        return new String[]{
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
        };
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != STORAGE_PERMISSION_REQUEST) {
            return;
        }

        boolean granted = true;
        for (int result : grantResults) {
            if (result != PackageManager.PERMISSION_GRANTED) {
                granted = false;
                break;
            }
        }

        if (granted) {
            executeAction(pendingAction);
        } else {
            showToast("Storage permission denied");
        }
        pendingAction = PendingAction.NONE;
    }

    private void executeAction(PendingAction action) {
        if (action == PendingAction.OPEN) {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            openImageLauncher.launch(intent);
            return;
        }

        if (action == PendingAction.SAVE_PNG || action == PendingAction.SAVE_JPG) {
            Bitmap bitmap = drawingView.exportCompositeBitmap();
            if (bitmap == null) {
                showToast("Nothing to save");
                return;
            }

            Bitmap.CompressFormat format = action == PendingAction.SAVE_JPG
                    ? Bitmap.CompressFormat.JPEG
                    : Bitmap.CompressFormat.PNG;
            try {
                Uri uri = FileUtils.saveBitmapToStorage(this, bitmap, format);
                showToast("Saved: " + uri);
            } catch (IOException e) {
                showToast("Save failed");
            }
        }
    }

    private String colorToHex(int color) {
        return String.format(Locale.US, "#%06X", (0xFFFFFF & color));
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics()
        );
    }

    private void showToast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
