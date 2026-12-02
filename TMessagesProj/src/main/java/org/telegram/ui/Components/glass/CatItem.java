package org.telegram.ui.Components.glass;

/** One row in a Cat page list: a type tag plus its payload. */
public final class CatItem {
    public final int type;
    public final Object data;

    public CatItem(int type, Object data) {
        this.type = type;
        this.data = data;
    }
}