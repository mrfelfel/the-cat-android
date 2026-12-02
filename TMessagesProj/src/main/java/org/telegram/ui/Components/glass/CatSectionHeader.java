package org.telegram.ui.Components.glass;

import android.content.Context;

import org.telegram.ui.Cells.HeaderCell;

/**
 * A section heading, using the app's own {@link HeaderCell}.
 *
 * <p>Every page used to draw its own label: 11sp, muted, inside the list, one
 * per page with slightly different padding. This is the actual settings-screen
 * header, so a list of offers under it reads like a group in the app rather than
 * a caption someone added.
 */
public class CatSectionHeader extends HeaderCell {

    public CatSectionHeader(Context context) {
        super(context, CatColors.header(), CatDims.LABEL_EDGE, 7, false, null);
        setBackgroundColor(CatColors.page());
    }
}
