package com.bibiagent.app;

import android.content.Context;
import android.graphics.Canvas;
import android.text.Layout;
import android.util.AttributeSet;
import android.widget.TextView;

/**
 * TextView that expands every wrapped line (except paragraph endings) to the
 * full content width. Android's built-in inter-word justification leaves CJK
 * lines ragged because Chinese text has no spaces, so each line is stretched
 * horizontally around its left edge while drawing.
 */
final class JustifiedTextView extends TextView {
    JustifiedTextView(Context context) {
        super(context);
    }

    JustifiedTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    JustifiedTextView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override // android.widget.TextView, android.view.View
    protected void onDraw(Canvas canvas) {
        Layout layout = getLayout();
        CharSequence text = getText();
        if (layout == null || text == null || layout.getLineCount() <= 1) {
            super.onDraw(canvas);
            return;
        }
        int width = layout.getWidth();
        if (width <= 0) {
            super.onDraw(canvas);
            return;
        }
        int lineCount = layout.getLineCount();
        int save = canvas.save();
        canvas.translate(getCompoundPaddingLeft(), getExtendedPaddingTop());
        for (int i = 0; i < lineCount; i++) {
            int lineStart = layout.getLineStart(i);
            int lineEnd = layout.getLineEnd(i);
            boolean paragraphEnd = i == lineCount - 1;
            if (!paragraphEnd && lineEnd > lineStart && lineEnd <= text.length()) {
                char last = text.charAt(lineEnd - 1);
                if (last == '\n' || last == '\r') {
                    paragraphEnd = true;
                }
            }
            float lineLeft = layout.getLineLeft(i);
            float lineRight = layout.getLineRight(i);
            float lineWidth = lineRight - lineLeft;
            float targetWidth = width - lineLeft;
            float scale = 1.0f;
            if (!paragraphEnd && lineWidth > 0.5f && targetWidth > lineWidth) {
                scale = targetWidth / lineWidth;
            }
            canvas.save();
            canvas.clipRect(0, layout.getLineTop(i), width, layout.getLineBottom(i));
            if (scale != 1.0f) {
                canvas.scale(scale, 1.0f, lineLeft, 0.0f);
            }
            layout.draw(canvas);
            canvas.restore();
        }
        canvas.restoreToCount(save);
    }
}
