package org.telegram.ui.Components.glass;

import android.content.Context;

/**
 * One line of a page's history: what happened, how long ago, and what it moved.
 * Shared by every page, so the history block at the bottom of Games, the
 * market, the leaderboard, invites and the city is literally the same row.
 */
public class CatHistoryCell extends CatRowCell {

    private static final int CELL_HEIGHT = CatDims.ROW_H_HISTORY;

    public CatHistoryCell(Context c) {
        super(c, CELL_HEIGHT);
    }

    public void set(CatModels.Activity a) {
        setAccent(0);
        rank(0);
        leadGlyph(a.delta > 0 ? "+" : a.delta < 0 ? "−" : "•", 0);
        texts(a.title, a.sub + " · " + CatUi.ago(a.whenMs));
        ltrTitle(false);
        if (a.delta > 0) {
            value("+" + CatUi.num(a.delta), CatColors.ink());
        } else if (a.delta < 0) {
            value("−" + CatUi.num(-a.delta), CatColors.muted());
        } else {
            value(null, CatColors.muted());
        }
        action(null, true, 0, null);
    }
}
