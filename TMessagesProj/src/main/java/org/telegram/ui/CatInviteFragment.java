package org.telegram.ui;

import org.telegram.ui.Components.glass.CatSectionHeader;
import org.telegram.ui.Components.glass.CatDims;
import org.telegram.ui.Components.glass.CatColors;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.glass.CatCodeTilesView;
import org.telegram.ui.Components.glass.CatHistoryCell;
import org.telegram.ui.Components.glass.CatItem;
import org.telegram.ui.Components.glass.CatModels;
import org.telegram.ui.Components.glass.CatRepo;
import org.telegram.ui.Components.glass.CatRowCell;
import org.telegram.ui.Components.glass.CatRtl;
import org.telegram.ui.Components.glass.CatUi;

/**
 * Invite friends: the user's code, what each friend is worth, the milestones
 * that unlock by count, and a field to enter someone else's code.
 */
public class CatInviteFragment extends CatPageFragment {

    private static final int T_HERO = 0;
    private static final int T_LABEL = 1;
    private static final int T_MILESTONE = 2;
    private static final int T_INVITEE = 3;
    private static final int T_CODE = 4;
    private static final int T_HISTORY = 5;
    private static final int T_ACT = 6;

    private CatModels.Invite data;
    private final java.util.List<CatModels.Activity> history = new java.util.ArrayList<>();

    @Override
    protected CharSequence pageTitle() {
        return CatText.get(R.string.CatInviteTitle);
    }

    @Override
    protected int extraTopDp() {
        return 8;
    }

    @Override
    protected boolean isRowClickable(int type) {
        return type == T_MILESTONE;
    }

    @Override
    protected void load() {
        CatRepo.get().invite((invite, err) -> {
            if (!alive() || invite == null) {
                return;
            }
            data = invite;
            rebuild();
        });
        CatRepo.get().history(CatModels.H_INVITE, (list, err) -> {
            if (!alive() || list == null) {
                return;
            }
            history.clear();
            history.addAll(list);
            rebuild();
        });
    }

    private void rebuild() {
        if (data == null) {
            // The history call can land before the invite itself; there is no
            // page to build until the invite arrives.
            return;
        }
        items.clear();
        items.add(new CatItem(T_HERO, null));
        items.add(new CatItem(T_LABEL, CatText.get(R.string.CatInviteMilestones)));
        for (CatModels.Milestone m : data.milestones) {
            items.add(new CatItem(T_MILESTONE, m));
        }
        items.add(new CatItem(T_LABEL, CatText.get(R.string.CatInviteFriends)));
        for (CatModels.Invitee f : data.friends) {
            items.add(new CatItem(T_INVITEE, f));
        }
        items.add(new CatItem(T_CODE, null));
        if (!history.isEmpty()) {
            items.add(new CatItem(T_HISTORY, null));
            for (CatModels.Activity a : history) {
                items.add(new CatItem(T_ACT, a));
            }
        }
        refreshAll();
    }

    @Override
    protected View createRow(Context context, int type) {
        switch (type) {
            case T_HERO:
                return hero(context);
            case T_LABEL:
            case T_HISTORY:         return new CatSectionHeader(context);
            case T_ACT:
                return new CatHistoryCell(context);
            case T_CODE:
                return codeRow(context);
            default:
                return new CatRowCell(context);
        }
    }

    private View hero(Context context) {
        final LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(CatRtl.start());
        col.setPadding(dp(20), dp(6), dp(20), dp(10));

        final TextView title = CatUi.text(context, 22, true, CatColors.ink());
        title.setText(CatText.get(R.string.CatInviteTitle));
        final TextView sub = CatUi.text(context, 13, false, CatColors.muted());
        sub.setText(CatText.get(R.string.CatInviteHeroSub));
        sub.setMaxLines(2);

        final CatCodeTilesView tiles = new CatCodeTilesView(context);
        final TextView share = CatUi.button(context, CatText.get(R.string.CatInviteShare), 0, false);
        share.setOnClickListener(v -> shareCode());
        final TextView summary = CatUi.text(context, 12.5f, false, CatColors.muted());
        summary.setText(CatText.get(R.string.CatInvitePerFriend) + " "
                + CatUi.num(data.perFriend) + "  ·  "
                + CatText.get(R.string.CatInviteJoinBonus) + " " + CatUi.num(data.joinBonus));
        tiles.setCode(data.code);

        col.addView(title, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        col.addView(sub, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));
        col.addView(tiles, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, 84, 0, 6, 0, 0));
        col.addView(share, CatRtl.linear(
                LayoutHelper.WRAP_CONTENT, 36, Gravity.CENTER_VERTICAL, 0, 4, 0, 0));
        col.addView(summary, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        share.setOnClickListener(v -> shareCode());
        return col;
    }

    private View codeRow(Context context) {
        final EditText field = new EditText(context);
        field.setHint(CatText.get(R.string.CatInviteCodeHint));
        field.setSingleLine(true);
        field.setTextSize(14);
        field.setTextColor(CatColors.ink());
        field.setHintTextColor(CatColors.muted());
        field.setTypeface(Typeface.MONOSPACE);
        field.setBackground(null);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        field.setGravity(CatRtl.start() | Gravity.CENTER_VERTICAL);
        field.setPadding(dp(14), 0, dp(14), 0);
        field.setTextDirection(View.TEXT_DIRECTION_LTR);

        final FrameLayout box = new FrameLayout(context);
        box.setBackground(CatUi.pill(0x00000000, CatColors.hair(), CatUi.R_PILL));
        box.addView(field, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL,
                4, 0, 4, 0));

        final FrameLayout wrap = new FrameLayout(context);
        wrap.setPadding(dp(14), dp(10), dp(14), dp(10));
        wrap.addView(box, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, 44, Gravity.CENTER_VERTICAL));
        wrap.setOnClickListener(v -> applyCode(field.getText().toString()));
        return wrap;
    }

    private void shareCode() {
        if (data == null) {
            return;
        }
        AndroidUtilities.addToClipboard(data.link);
        BulletinFactory.of(this).createCopyBulletin(data.link).show();
    }

    private void applyCode(String code) {
        if (code == null || code.trim().isEmpty()) {
            return;
        }
        CatRepo.get().applyInviteCode(code.trim(), (bonus, err) -> {
            if (!alive() || bonus == null) {
                return;
            }
            BulletinFactory.of(this).createSimpleBulletin(
                    R.raw.contact_check, CatText.get(R.string.CatInviteApplied)).show();
            load();
        });
    }

    @Override
    protected void bindRow(View v, CatItem item, int position) {
        switch (item.type) {
            case T_LABEL:
                ((CatSectionHeader) v).setText((CharSequence) item.data);
                break;
            case T_HISTORY:
                ((CatSectionHeader) v).setText(CatText.get(R.string.CatHistory));
                break;
            case T_ACT:
                ((CatHistoryCell) v).set((CatModels.Activity) item.data);
                break;
            case T_MILESTONE: {
                final CatModels.Milestone m = (CatModels.Milestone) item.data;
                final CatRowCell c = (CatRowCell) v;
                final int active = data.activeCount();
                c.setAccent(0);
                c.rank(0);
                c.leadGlyph(CatUi.num(m.friends), 0);
                c.texts(CatText.get(R.string.CatInviteMilestone) + " " + CatUi.num(m.friends),
                        CatText.get(R.string.CatInviteFriendsJoined));
                c.ltrTitle(false);
                c.value("+" + CatUi.num(m.reward), CatColors.ink());
                if (m.claimed) {
                    c.action(CatText.get(R.string.CatInviteClaimed), true, 0, null);
                } else if (active >= m.friends) {
                    c.action(CatText.get(R.string.CatInviteClaim), false, 0, x -> claim(m));
                } else {
                    c.action(null, true, 0, null);
                }
                break;
            }
            case T_INVITEE: {
                final CatModels.Invitee f = (CatModels.Invitee) item.data;
                final CatRowCell c = (CatRowCell) v;
                c.setAccent(0);
                c.rank(0);
                c.leadAvatar(f.userId, f.name);
                c.texts(f.name, f.active ? f.when : CatText.get(R.string.CatInvitePending));
                c.ltrTitle(false);
                c.value(f.earned > 0 ? "+" + CatUi.num(f.earned) : null,
                        f.active ? CatColors.ink() : CatColors.muted());
                c.action(null, true, 0, null);
                break;
            }
        }
    }

    @Override
    protected void onRowClick(View view, CatItem item, int position) {
        if (item.type == T_MILESTONE) {
            final CatModels.Milestone m = (CatModels.Milestone) item.data;
            if (!m.claimed && data.activeCount() >= m.friends) {
                claim(m);
            }
        }
    }

    private void claim(CatModels.Milestone m) {
        CatRepo.get().claimMilestone(m.id, (reward, err) -> {
            if (alive()) {
                load();
            }
        });
    }
}
