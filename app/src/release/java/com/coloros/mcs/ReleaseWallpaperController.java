package com.coloros.mcs;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/** Custom console wallpaper: picker, preview dialog, persisted bitmap and window layer. */
final class ReleaseWallpaperController {
    static final int REQUEST_PICK = 509;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private final Activity activity;
    private final ReleaseUi ui;
    private final FrameLayout windowFrame;
    private final BooleanSupplier appearanceVisible;
    private final Runnable onChange;

    private Bitmap wallpaper;
    private View layer;
    private Uri pending;
    private boolean busy;

    ReleaseWallpaperController(Activity activity, ReleaseUi ui, FrameLayout windowFrame,
            BooleanSupplier appearanceVisible, Runnable onChange) {
        this.activity = activity;
        this.ui = ui;
        this.windowFrame = windowFrame;
        this.appearanceVisible = appearanceVisible;
        this.onChange = onChange;
    }

    Uri pending() {
        return pending;
    }

    void restorePending(Uri photo) {
        preview(photo);
    }

    /** The card shown on the appearance settings page. */
    void addCard(LinearLayout host) {
        var card = ui.vertical();
        card.addView(ui.sectionTitle("自定义壁纸"));
        card.addView(ui.gap(10));
        if (wallpaper != null) {
            addPreview(card, wallpaper);
            card.addView(ui.gap(10));
        }
        var choose = ui.button(wallpaper == null ? "选择照片" : "更换壁纸", true);
        choose.setEnabled(!busy);
        choose.setOnClickListener(view -> choose());
        if (wallpaper == null) {
            card.addView(choose, ui.matchWrap());
        } else {
            var reset = ui.button("恢复默认", false);
            reset.setEnabled(!busy);
            reset.setOnClickListener(view -> store(null));
            card.addView(ReleaseDialog.actions(activity, ui, reset, choose), ui.matchWrap());
        }
        host.addView(card, ui.matchWrap());
    }

    private void addPreview(LinearLayout host, Bitmap bitmap) {
        var thumbnail = image(bitmap, ImageView.ScaleType.CENTER_INSIDE);
        thumbnail.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                var bounds = new RectF(thumbnail.getDrawable().getBounds());
                thumbnail.getImageMatrix().mapRect(bounds);
                outline.setRoundRect(Math.round(bounds.left), Math.round(bounds.top),
                        Math.round(bounds.right), Math.round(bounds.bottom), ui.dp(12));
            }
        });
        thumbnail.setClipToOutline(true);
        host.addView(thumbnail, new LinearLayout.LayoutParams(-1, ui.dp(160)));
    }

    private ImageView image(Bitmap bitmap, ImageView.ScaleType scaleType) {
        var image = new ImageView(activity);
        image.setImageBitmap(bitmap);
        image.setScaleType(scaleType);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    private void update(Bitmap bitmap) {
        wallpaper = bitmap;
        if (layer != null) windowFrame.removeView(layer);
        layer = null;
        if (bitmap != null) {
            var frame = new FrameLayout(activity);
            frame.addView(image(bitmap, ImageView.ScaleType.CENTER_CROP),
                    new FrameLayout.LayoutParams(-1, -1));
            frame.setForeground(new ColorDrawable(
                    androidx.core.graphics.ColorUtils.setAlphaComponent(ui.GROUND_SOFT, 164)));
            layer = frame;
            windowFrame.addView(layer, 0, new FrameLayout.LayoutParams(-1, -1));
        }
    }

    void load() {
        var context = activity.getApplicationContext();
        WORKER.execute(() -> {
            try {
                var bitmap = ReleaseWallpaper.load(context);
                if (bitmap != null) activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    update(bitmap);
                    onChange.run();
                });
            } catch (RuntimeException ignored) {
            } catch (java.io.IOException ignored) { }
        });
    }

    void choose() {
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                var picker = new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES)
                        .setType("image/*");
                try {
                    activity.startActivityForResult(picker, REQUEST_PICK);
                    return;
                } catch (android.content.ActivityNotFoundException unavailable) { }
            }
            var picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                    .addCategory(Intent.CATEGORY_OPENABLE);
            activity.startActivityForResult(picker, REQUEST_PICK);
        } catch (RuntimeException unavailable) {
            toast("无法打开照片选择器");
        }
    }

    void preview(Uri photo) {
        pending = photo;
        busy = true;
        var context = activity.getApplicationContext();
        WORKER.execute(() -> {
            Bitmap bitmap = null;
            try {
                bitmap = ReleaseWallpaper.decode(context, photo);
            } catch (RuntimeException ignored) {
            } catch (java.io.IOException ignored) { }
            Bitmap result = bitmap;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                busy = false;
                if (!appearanceVisible.getAsBoolean()) {
                    pending = null;
                    return;
                }
                if (result == null) {
                    pending = null;
                    showError("无法读取这张照片，请选择其他照片。");
                } else {
                    showPreview(result);
                }
            });
        });
    }

    private void showPreview(Bitmap bitmap) {
        var surface = ReleaseDialog.create(activity, ui, "壁纸预览", null);
        addPreview(surface.card, bitmap);
        surface.card.addView(ui.gap(12));
        var replace = ui.button("换一张", false);
        replace.setOnClickListener(view -> {
            surface.dialog.dismiss();
            choose();
        });
        var apply = ui.button("应用壁纸", true);
        apply.setOnClickListener(view -> {
            surface.dialog.dismiss();
            store(bitmap);
        });
        surface.dialog.setOnDismissListener(dialog -> pending = null);
        surface.card.addView(ReleaseDialog.actions(activity, ui, replace, apply), ui.matchWrap());
        var cancel = ui.button("取消", false);
        cancel.setOnClickListener(view -> surface.dialog.dismiss());
        surface.card.addView(ui.gap(8));
        surface.card.addView(cancel, ui.matchWrap());
        surface.present();
    }


    private void store(Bitmap bitmap) {
        busy = true;
        onChange.run();
        var context = activity.getApplicationContext();
        WORKER.execute(() -> {
            try {
                if (bitmap == null) ReleaseWallpaper.clear(context);
                else ReleaseWallpaper.save(context, bitmap);
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    busy = false;
                    update(bitmap);
                    onChange.run();
                });
            } catch (RuntimeException error) {
                reportStoreFailure(bitmap);
            } catch (java.io.IOException error) {
                reportStoreFailure(bitmap);
            }
        });
    }

    private void reportStoreFailure(Bitmap bitmap) {
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            busy = false;
            onChange.run();
            showError(bitmap == null ? "无法恢复默认壁纸，请重试。"
                    : "无法保存壁纸，请检查可用空间后重试。");
        });
    }

    private void showError(String message) {
        var surface = ReleaseDialog.create(activity, ui, "自定义壁纸", message);
        var cancel = ui.button("返回外观", false);
        cancel.setOnClickListener(view -> surface.dialog.dismiss());
        var retry = ui.button("重新选择", true);
        retry.setOnClickListener(view -> {
            surface.dialog.dismiss();
            choose();
        });
        surface.card.addView(ReleaseDialog.actions(activity, ui, cancel, retry), ui.matchWrap());
        surface.present();
    }

    private void toast(String message) {
        android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_SHORT).show();
    }
}
