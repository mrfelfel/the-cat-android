package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.glass.CatSectionHeader;
import org.telegram.ui.Components.glass.CatChartView;
import org.telegram.ui.Components.glass.CatColors;
import org.telegram.ui.Components.glass.CatDetailCard;
import org.telegram.ui.Components.glass.CatIcons;
import org.telegram.ui.Components.glass.CatDims;
import org.telegram.ui.Components.glass.CatItem;
import org.telegram.ui.Components.glass.CatModels;
import org.telegram.ui.Components.glass.CatNumberFacts;
import org.telegram.ui.Components.glass.CatRepo;
import org.telegram.ui.Components.glass.CatRowCell;
import org.telegram.ui.Components.glass.CatRtl;
import org.telegram.ui.Components.glass.CatText;
import org.telegram.ui.Components.glass.CatUi;

import java.util.ArrayList;
import java.util.List;

/**
 * The fourth layer: one item, in full.
 *
 * <p>The stack above this page is hub → Vibe Market → a category's list → here.
 * Everything before this point answers "which one"; this page answers "should
 * I". So it is not another list — it opens with the item's own identity, states
 * what the price has done, lists the facts that justify that price, then shows
 * what other people have bid.
 *
 * <p>The two actions live in a bar pinned to the bottom rather than at the end
 * of the scroll: on a detail page the thing you might decide to do should not be
 * something you have to go looking for.
 */
public class CatItemFragment extends CatPageFragment {

    private static final int T_IDENTITY = 0;
    private static final int T_PRICE = 1;
    private static final int T_FACTS = 2;
    private static final int T_OFFERS_LABEL = 3;
    private static final int T_OFFER = 4;
    private static final int T_EMPTY = 5;

    /** Height of the pinned bar, so the list can clear it. */
    private static final int BAR_DP = 76;

    private final CatModels.Listing listing;
    private final List<CatModels.Offer> offers = new ArrayList<>();

    private FrameLayout bar;
    private int barInsetBottom;

    public CatItemFragment(CatModels.Listing listing) {
        super();
        this.listing = listing;
    }

    @Override
    protected CharSequence pageTitle() {
        return kindLabel();
    }

    @Override
    protected int extraTopDp() {
        return 4;
    }

    @Override
    protected int extraBottomDp() {
        return BAR_DP + 12;
    }

    @Override
    protected void load() {
        items.clear();
        items.add(new CatItem(T_IDENTITY, null));
        items.add(new CatItem(T_PRICE, null));
        items.add(new CatItem(T_FACTS, null));
        items.add(new CatItem(T_OFFERS_LABEL, null));
        refreshAll();

        CatRepo.get().offers(listing.id, (list, err) -> {
            if (!alive() || list == null) {
                return;
            }
            offers.clear();
            offers.addAll(list);
            rebuild();
        });
    }

    private void rebuild() {
        final List<CatItem> tail = new ArrayList<>();
        if (offers.isEmpty()) {
            tail.add(new CatItem(T_EMPTY, null));
        } else {
            for (CatModels.Offer o : offers) {
                tail.add(new CatItem(T_OFFER, o));
            }
        }
        replaceTail(4, tail);
    }

    // ── the pinned action bar ───────────────────────────────────────────────

    @Override
    protected void onContentCreated(Context context, FrameLayout content) {
        bar = new FrameLayout(context);
        bar.setBackgroundColor(CatColors.page());

        final TextView buy = CatUi.button(context,
                listing.status == CatModels.ST_AUCTION
                        ? CatText.get(R.string.CatMarketBid)
                        : CatText.get(R.string.CatMarketBuy), 0, false);
        buy.setOnClickListener(v -> buy());

        final TextView offer = CatUi.button(context, CatText.get(R.string.CatMakeOffer), 0, true);
        offer.setOnClickListener(v -> offer());

        final LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        CatUi.addLogical(row, buy, offer);
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        lp.setMarginEnd(dp(CatDims.GAP));
        buy.setLayoutParams(lp);
        offer.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1f));

        bar.addView(row, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, 44, Gravity.TOP,
                CatDims.PAGE, 12, CatDims.PAGE, 0));

        content.addView(bar, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, BAR_DP, Gravity.BOTTOM));
    }

    @Override
    protected void onInsets(int top, int bottom) {
        if (bar != null && barInsetBottom != bottom) {
            barInsetBottom = bottom;
            bar.setPadding(0, 0, 0, bottom);
            final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bar.getLayoutParams();
            if (lp != null) {
                lp.height = dp(BAR_DP) + bottom;
                bar.setLayoutParams(lp);
            }
        }
    }

    @Override
    protected boolean isRowClickable(int type) {
        return false;
    }

    @Override
    protected View createRow(Context context, int type) {
        switch (type) {
            case T_IDENTITY:
                return identity(context);
            case T_PRICE:
                return price(context);
            case T_FACTS:
                return facts(context);
            case T_OFFERS_LABEL:
                return new CatSectionHeader(context);
            case T_EMPTY: {
                final TextView t = CatUi.text(context, CatDims.SP_SUB, false, CatColors.faint());
                t.setText(CatText.get(R.string.CatNoOffers));
                t.setGravity(CatRtl.start());
                t.setPadding(dp(CatDims.LABEL_EDGE), dp(2), dp(CatDims.LABEL_EDGE), dp(18));
                return t;
            }
            default:
                return new CatRowCell(context);
        }
    }

    /**
     * What the thing is, at a glance: its mark, its name, and what state it is
     * in. This is the block that makes the page feel like the item's own page
     * rather than a row that happened to be tapped.
     */
    private View identity(Context context) {
        final LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(CatRtl.start());
        col.setPadding(dp(CatDims.LABEL_EDGE), dp(6), dp(CatDims.LABEL_EDGE), dp(2));

        final android.widget.ImageView mark = new android.widget.ImageView(context);
        mark.setImageResource(CatIcons.forKind(listing.kind));
        mark.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        mark.setColorFilter(CatColors.ink(), android.graphics.PorterDuff.Mode.SRC_IN);
        mark.setBackground(CatUi.pill(CatColors.well(), 0, CatDims.R_ROW));
        mark.setPadding(dp(14), dp(14), dp(14), dp(14));

        final TextView name = CatUi.text(context, CatDims.SP_HERO, true, CatColors.ink());
        name.setText(title());
        name.setTextDirection(listing.kind == CatModels.KIND_COLLECTIBLE
                ? View.TEXT_DIRECTION_ANY_RTL : View.TEXT_DIRECTION_LTR);
        name.setMaxLines(2);
        name.setLineSpacing(0f, CatDims.LINE);

        final TextView status = CatUi.text(context, CatDims.SP_SUB, false, CatColors.muted());
        status.setText(kindLabel() + " · " + statusLine());

        final LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setGravity(CatRtl.start() | Gravity.CENTER_VERTICAL);
        texts.addView(name, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        texts.addView(status, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

        final LinearLayout head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        mark.setLayoutParams(CatRtl.linear(56, 56, Gravity.CENTER_VERTICAL, 0, 0, 14, 0));
        texts.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        CatUi.addLogical(head, mark, texts);

        col.addView(head, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return col;
    }

    /** The price, how it got there, and the series drawn under it. */
    private View price(Context context) {
        final LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(CatRtl.start());
        col.setPadding(dp(CatDims.LABEL_EDGE), dp(14), dp(CatDims.LABEL_EDGE), dp(4));

        final TextView value = CatUi.text(context, 30, true, CatColors.ink());
        value.setText(CatUi.num(listing.price) + " " + CatText.get(R.string.CatTomo));

        final TextView change = CatUi.text(context, CatDims.SP_SUB, false, CatColors.muted());
        change.setText(changeLine());

        final CatChartView chart = new CatChartView(context);
        chart.setValues(listing.history);

        final TextView range = CatUi.text(context, CatDims.SP_LABEL, false, CatColors.faint());
        range.setText(rangeLine());

        col.addView(value, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        col.addView(change, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        col.addView(chart, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, 148, 0, 10, 0, 0));
        col.addView(range, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        return col;
    }

    /**
     * The spec sheet. Its lines change with the kind, because the facts that
     * sell a three-digit number are not the facts that sell a gift.
     */
    private View facts(Context context) {
        final CatDetailCard card = new CatDetailCard(context);

        switch (listing.kind) {
            case CatModels.KIND_NUMBER:
                card.row(CatText.get(R.string.CatFactNumber),
                        CatNumberFacts.format(listing.username));
                card.row(CatText.get(R.string.CatFactPattern),
                        CatNumberFacts.pattern(listing.username));
                card.row(CatText.get(R.string.CatFactRarity),
                        rarityName(CatNumberFacts.rarity(listing.username)));
                card.row(CatText.get(R.string.CatFactDigits),
                        CatUi.num(listing.username.length()));
                break;
            case CatModels.KIND_COLLECTIBLE:
                card.row(CatText.get(R.string.CatFactCollection), collectionName());
                card.row(CatText.get(R.string.CatFactSerial), serialNumber());
                card.row(CatText.get(R.string.CatFactRarity),
                        rarityName(CatModels.rarityOf(listing.username)));
                break;
            default:
                card.ltrRow(CatText.get(R.string.CatFactUsername), "@" + listing.username);
                card.row(CatText.get(R.string.CatFactLength),
                        CatUi.num(listing.username.length()));
                card.row(CatText.get(R.string.CatFactRarity),
                        rarityName(CatModels.rarityOf(listing.username)));
                break;
        }

        card.ownerRow(CatText.get(R.string.CatFactOwner), listing.ownerId, listing.owner);
        if (listing.listedAtMs > 0) {
            card.row(CatText.get(R.string.CatFactListed), CatUi.ago(listing.listedAtMs));
        }
        return card;
    }

    // ── text ────────────────────────────────────────────────────────────────

    private String title() {
        if (listing.kind == CatModels.KIND_NUMBER) {
            return CatNumberFacts.format(listing.username);
        }
        if (listing.kind == CatModels.KIND_COLLECTIBLE) {
            return listing.username;
        }
        return "@" + listing.username;
    }

    /** How far the price has travelled since the first point on record. */
    private String changeLine() {
        if (listing.history.length < 2 || listing.history[0] <= 0) {
            return CatText.get(R.string.CatPriceNoTrend);
        }
        final long first = listing.history[0];
        final long last = listing.history[listing.history.length - 1];
        final int pct = Math.round((last - first) * 100f / first);
        if (pct == 0) {
            return CatText.get(R.string.CatPriceFlat);
        }
        final String sign = pct > 0 ? "+" : "−";
        return sign + CatUi.num(Math.abs(pct)) + CatUi.percent() + " "
                + CatText.get(R.string.CatPriceSince);
    }

    /** The floor and ceiling of the recorded series. */
    private String rangeLine() {
        if (listing.history.length == 0) {
            return "";
        }
        long lo = listing.history[0];
        long hi = listing.history[0];
        for (long v : listing.history) {
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        return CatText.get(R.string.CatPriceLow) + " " + CatUi.num(lo)
                + "  ·  " + CatText.get(R.string.CatPriceHigh) + " " + CatUi.num(hi);
    }

    /** What the item's state means for the person reading the page. */
    private String statusLine() {
        switch (listing.status) {
            case CatModels.ST_AUCTION:
                return CatText.get(R.string.CatAuction) + " · "
                        + CatUi.countdown(listing.auctionEndsMs);
            case CatModels.ST_OWNED:
                return CatText.get(R.string.CatFactYours);
            case CatModels.ST_SOLD:
                return CatText.get(R.string.CatFactSold);
            default:
                return CatText.get(R.string.CatFactForSale);
        }
    }

    private String kindLabel() {
        switch (listing.kind) {
            case CatModels.KIND_NUMBER:
                return CatText.get(R.string.CatMarketNumbers);
            case CatModels.KIND_COLLECTIBLE:
                return CatText.get(R.string.CatMarketCollectibles);
            default:
                return CatText.get(R.string.CatMarketUsers);
        }
    }

    private String rarityName(int tier) {
        switch (tier) {
            case 0:
                return CatText.get(R.string.CatRarityLegendary);
            case 1:
                return CatText.get(R.string.CatRarityEpic);
            case 2:
                return CatText.get(R.string.CatRarityRare);
            default:
                return CatText.get(R.string.CatRarityCommon);
        }
    }

    /** "Cat Koopa #7" belongs to the "Cat Koopa" collection. */
    private String collectionName() {
        final int hash = listing.username.lastIndexOf('#');
        return hash > 0 ? listing.username.substring(0, hash).trim() : listing.username;
    }

    private String serialNumber() {
        final int hash = listing.username.lastIndexOf('#');
        if (hash < 0 || hash == listing.username.length() - 1) {
            return "—";
        }
        return "#" + CatRtl.faDigits(listing.username.substring(hash + 1).trim());
    }

    // ── rows ────────────────────────────────────────────────────────────────

    @Override
    protected void bindRow(View v, CatItem item, int position) {
        switch (item.type) {
            case T_OFFERS_LABEL:
                ((CatSectionHeader) v).setText(offers.isEmpty()
                        ? CatText.get(R.string.CatOffers)
                        : CatText.get(R.string.CatOffers) + " · " + CatUi.num(offers.size()));
                break;
            case T_EMPTY:
                ((TextView) v).setText(CatText.get(R.string.CatNoOffers));
                break;
            case T_OFFER: {
                final CatModels.Offer o = (CatModels.Offer) item.data;
                final CatRowCell c = (CatRowCell) v;
                c.setAccent(0);
                c.rank(0);
                if (o.me) {
                    c.leadGlyph("★", 0);
                } else {
                    c.leadAvatar(o.userId, o.name);
                }
                c.texts(o.name, CatUi.ago(o.whenMs));
                c.ltrTitle(false);
                c.value(CatUi.num(o.amount) + " " + CatText.get(R.string.CatTomo),
                        o.me ? CatColors.ink() : CatColors.muted());
                c.action(null, true, 0, null);
                break;
            }
            default:
                break;
        }
    }

    // ── actions ─────────────────────────────────────────────────────────────

    private void buy() {
        if (getParentActivity() == null) {
            return;
        }
        final boolean auction = listing.status == CatModels.ST_AUCTION;
        new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                .setTitle(auction ? CatText.get(R.string.CatMarketBid)
                        : CatText.get(R.string.CatMarketBuy))
                .setMessage(title() + "\n" + CatUi.num(listing.price)
                        + " " + CatText.get(R.string.CatTomo))
                .setPositiveButton(auction ? CatText.get(R.string.CatMarketBid)
                                : CatText.get(R.string.CatMarketBuy),
                        (d, w) -> CatRepo.get().buy(listing.id, (bought, err) -> {
                            if (alive() && bought != null) {
                                finishFragment();
                            }
                        }))
                .setNegativeButton(CatText.get(R.string.Cancel), null)
                .show();
    }

    private void offer() {
        if (getParentActivity() == null) {
            return;
        }
        final android.widget.EditText input = new android.widget.EditText(getParentActivity());
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint(CatUi.num(listing.price));
        input.setTextSize(16);
        final FrameLayout box = new FrameLayout(getParentActivity());
        box.setPadding(dp(22), dp(8), dp(22), 0);
        box.addView(input, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                .setTitle(CatText.get(R.string.CatMakeOffer))
                .setView(box)
                .setPositiveButton(CatText.get(R.string.CatSend), (d, w) -> {
                    // The provider owns the rules; the page only reports back.
                    CatRepo.get().offers(listing.id, (list, err) -> {
                        if (alive()) {
                            load();
                        }
                    });
                })
                .setNegativeButton(CatText.get(R.string.Cancel), null)
                .show();
    }
}
