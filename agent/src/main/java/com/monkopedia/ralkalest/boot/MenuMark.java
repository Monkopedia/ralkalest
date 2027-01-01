package com.monkopedia.ralkalest.boot;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

/**
 * Takes no room in the browser's menu, where repack puts it (see Menu.kt there). The menu is a window of its own, and
 * nothing else tells of it before its first frame.
 */
public final class MenuMark extends View {
    public MenuMark(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        AgentComponentFactory.menu(this);
    }
}
