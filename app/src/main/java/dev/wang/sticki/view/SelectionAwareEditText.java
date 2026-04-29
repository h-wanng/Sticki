package dev.wang.sticki.view;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatEditText;

public class SelectionAwareEditText extends AppCompatEditText {

    public interface SelectionChangedListener {
        void onSelectionChanged(int selStart, int selEnd);
    }

    private SelectionChangedListener selectionChangedListener;

    public SelectionAwareEditText(Context context) {
        super(context);
    }

    public SelectionAwareEditText(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public SelectionAwareEditText(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setSelectionChangedListener(@Nullable SelectionChangedListener listener) {
        selectionChangedListener = listener;
    }

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        if (selectionChangedListener != null) {
            selectionChangedListener.onSelectionChanged(selStart, selEnd);
        }
    }
}
