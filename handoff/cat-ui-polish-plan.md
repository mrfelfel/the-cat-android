# The Cat — UI Polish Plan

A precise, numbered plan for making the Cat hub and its pages read as part of
Telegram rather than a skin laid over it. Each item states the defect, the
measurement, and the fix. Numbers are dp unless marked sp.

---

## 0. What is actually broken

Measured from the current code, not guessed.

| # | Defect | Where | Evidence |
| --- | --- | --- | --- |
| 1 | Square tile text collides with the icon | `CatFeatureCard` | Hub row is `gridRowDp` = 96–132dp. Text needs `24 (bottom) + 32 (sub, 2 lines) + 4 + 20 (title) = 80dp`, so it starts at `h − 104`. Icon ends at `17 + 46 = 63dp`. At `h = 132` the text starts at 28dp — **35dp under the icon**. |
| 2 | Subtitle clipped on tiles | same | Consequence of #1: the second subtitle line is drawn over the icon plate. |
| 3 | Two different tile heights | hub vs market | Hub cell 132dp, `CatTilesCell` 152dp, card default 146dp. Three numbers for one component. |
| 4 | Borders are hardcoded white | `CatUi.HAIR` | `0x33FFFFFF` ignores the theme. A light theme draws white-on-white. |
| 5 | Panel is a black plate | `CatGlassPainter.panelColor()` | `windowBackgroundGray × 0.55` is darker than any Telegram surface. |
| 6 | Ink is hardcoded white | `CatUi.TEXT/MUTED` | Same problem as #4 on a light theme. |
| 7 | Mission card's count floats in a corner | `CatMissionCard` | A 24dp pill 20dp from the far edge, 96dp reserved out of the text width. It reads as debris, not information. |
| 8 | Sky is noisier than Telegram | `CatFogSky` | Five fog blobs, 40 stars, a light pool — three effects where one will do. |
| 9 | Row and card radii disagree | everywhere | Glass cell 16dp, glass painter 18dp, pill 99dp, plate 12dp. |

---

## 1. Colour — one module, derived from the app

Create `CatColors`. Nothing else computes a colour.

```
ink        = theme luminance > 0.5 ? black : white      // primary text
muted      = ink @ 62%
faint      = ink @ 38%
hair       = Theme.key_divider                          // every border
panel      = themeBackgroundWhite @ 62%, over the sky   // every card body
well       = ink @ 8%                                   // inset chips, icon plate
```

- Every `CatUi.TEXT/MUTED/HAIR` call site moves to `CatColors`.
- The sky keeps the theme background; the accent appears once, at ≤8% alpha,
  in a single glow near the top. No second hue anywhere.

**Acceptance:** switching the app to a light theme leaves every Cat page legible
and every border visible.

---

## 2. Type — one scale, one line height

| Token | Size | Use |
| --- | --- | --- |
| `T_TITLE` | 15sp medium | card title, row title |
| `T_SUB` | 12sp regular | card subtitle, row subtitle |
| `T_HERO` | 22sp medium | page hero title |
| `T_NUM` | 20sp medium | wallet value, row value |
| `T_LABEL` | 11sp medium | section labels, badges |

- Line spacing `1.15` on every multi-line label (currently 1.08 on tiles, none
  elsewhere).
- Section labels get `12dp` above / `6dp` below, always.
- Remove `CatDims.SP_*` and `CatUi`'s ad-hoc sizes; both read from here.

---

## 3. Spacing — a 4dp grid

| Token | Value | Where |
| --- | --- | --- |
| `S_PAGE` | 14dp | page side margin (rows, tiles) |
| `S_CARD` | 16dp | inside a card, text to rim |
| `S_GAP` | 8dp | between two cards in one row |
| `S_SECTION` | 12dp | between sections |

Replace the current mix of 14 / 16 / 18 / 20 / 21 / 24.

---

## 4. Cards — geometry that cannot collide

**`CatFeatureCard`** is rebuilt as a vertical column, not two absolutely
positioned blocks:

```
LinearLayout (vertical, fill, padding: 16 sides, 16 top, 16 bottom)
├─ icon row        height 46, icon aligned to the far edge
├─ spacer          height 0, weight 1      ← absorbs any extra height
└─ text column     title (1 line) + 4dp + subtitle (2 lines)
```

The weighted spacer is the whole trick: it pushes the text to the bottom when
the card is tall, collapses to zero when it is short, and in no case can the two
blocks overlap. Minimum height becomes `16 + 46 + 8 + 20 + 4 + 32 + 16 = 142dp`.

- Square tile: **156dp**, both on the hub and in the market.
- Wide tile: **96dp**, text vertically centred beside the icon.
- One `CatDims.TILE_H`, `CatDims.TILE_WIDE_H`; the hub's `gridRowDp` reads them
  instead of computing its own ratio.

**`CatMissionCard`**: title, one-line subtitle, then a bottom row of
`[ CTA ] · ۵ آیتم` on one baseline. No floating corner pill.

**`CatGlassCell` / rows**: height 80dp, side 14dp, radius 16dp — one value
shared by the painter instead of 16 in one place and 18 in another.

---

## 5. Sky — quieter

- Keep the theme-derived vertical gradient.
- Fog: three blobs instead of five, alpha ≤ 6%.
- Stars: removed. Telegram has no starfield; the drift alone carries the life.
- The accent appears once, in a single top glow at 8%.

---

## 6. Order of work

1. `CatColors` + migrate every call site.
2. `CatDims` → spacing/type tokens; delete the old names.
3. `CatFeatureCard` rebuild (column + spacer).
4. `CatMissionCard` bottom-row layout.
5. `CatTilesCell`, hub grid use the shared height.
6. `CatGlassCell`, `CatGlassPainter`, `CatRowCell` radius/height.
7. `CatFogSky` simplification.
8. Build, install, review on device.

---

## 7. Acceptance

- No card's text can overlap its artwork at any row height in 96–200dp.
- Every border colour changes with the theme.
- The hub, the market landing and the market list use one tile height.
- A light theme renders every page legibly.
