package com.coloros.mcs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.ViewGroup;
import android.widget.LinearLayout;

final class ReleaseStoneLayout extends LinearLayout {
    private static final float GRADIENT_X = (float) Math.sin(Math.toRadians(120));
    private static final float GRADIENT_Y = .5f;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int radius;
    private int topColor;
    private int bottomColor;
    private Shader fillShader;

    ReleaseStoneLayout(Context context) {
        this(context, context.getResources().getDisplayMetrics().density);
    }

    ReleaseStoneLayout(Context context, float density) {
        super(context);
        setWillNotDraw(false);
        setClipToPadding(false);
        setOrientation(VERTICAL);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(density);
        configure(Math.round(22 * density), context.getColor(R.color.opush_stone_top),
                context.getColor(R.color.opush_stone_base), context.getColor(R.color.opush_stone_edge));
    }

    void configure(int radiusPx, int top, int bottom, int edge) {
        radius = radiusPx;
        rim.setColor(edge);
        if (topColor != top || bottomColor != bottom) {
            topColor = top;
            bottomColor = bottom;
            updateFill(getWidth(), getHeight());
        }
        invalidate();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        updateFill(width, height);
    }

    private void updateFill(int width, int height) {
        fillShader = null;
        if (width > 0 && height > 0 && topColor != bottomColor) {
            float length = width * GRADIENT_X + height * GRADIENT_Y;
            float startX = (width - length * GRADIENT_X) / 2f;
            float startY = (height - length * GRADIENT_Y) / 2f;
            fillShader = new LinearGradient(startX, startY,
                    startX + length * GRADIENT_X * .7f, startY + length * GRADIENT_Y * .7f,
                    topColor, bottomColor, Shader.TileMode.CLAMP);
        }
        fill.setColor(topColor);
        fill.setShader(fillShader);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, fill);
        float inset = rim.getStrokeWidth() / 2f;
        canvas.drawRoundRect(inset, inset, getWidth() - inset, getHeight() - inset,
                radius - inset, radius - inset, rim);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getParent() instanceof ViewGroup) {
            ((ViewGroup) getParent()).setClipChildren(false);
            ((ViewGroup) getParent()).setClipToPadding(false);
        }
    }
}
