#!/usr/bin/env python3
"""Generate every launcher/splash asset for one brand pack.

    python3 scripts/brand-assets.py brands/vibe

Reads the pack's brand.png (a square source logo) and brand.json, then writes the
res tree this project's manifest expects into a generated directory that both
app modules wire into their build-type source sets:

    <pack>/build/res/mipmap-*/ic_launcher{,_round,_foreground,_monochrome}.png
    <pack>/build/res/mipmap-anydpi-v26/ic_launcher{,_round}.xml
    <pack>/build/res/drawable/ic_launcher_background_gradient.xml
    <pack>/build/res/drawable-*/notification.png
    <pack>/build/res/drawable-nodpi/server_brand.png
    <pack>/build/res/values/strings.xml

Every one of these names already exists in the library or the app's main res, so
a brand only overrides -- it never adds a resource the library does not expect.
That keeps the work pure asset generation in the app module; the library is not
recompiled for a brand, so its R8 output and native .so stay shared across brands.

The alternate-icon picker (Settings > Themes > App Icon) is turned off in branded
builds, so the stock Telegram-coloured tiles it shows are not generated here.
"""
import json
import os
import sys

from PIL import Image, ImageDraw

DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}


def load_source(pack_dir):
    src = os.path.join(pack_dir, "brand.png")
    if not os.path.exists(src):
        sys.exit("missing %s (a square PNG, ideally 1024x1024, with the brand mark)" % src)
    img = Image.open(src).convert("RGBA")
    w, h = img.size
    if w != h:
        side = min(w, h)
        left, top = (w - side) // 2, (h - side) // 2
        img = img.crop((left, top, left + side, top + side))
    return img


def write_png(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, "PNG", optimize=True)


def glyph_silhouette(src, size, mark_px):
    """Return a white glyph mask of the logo's near-white mark.

    The source is a coloured disc with a light mark on it. A themed icon needs
    the mark alone, so keep pixels that are both opaque and bright, then paint
    them flat white. The mark is drawn at `mark_px` and centred in the `size`
    canvas, so a themed icon shows the same mark at the same scale as the
    adaptive foreground rather than a larger, edge-hugging glyph. Falling back
    to the disc's alpha when the mark is not detected would produce a solid
    blob, so an empty mask is treated as "no glyph" and the caller keeps the
    full disc instead.
    """
    img = src.resize((mark_px, mark_px), Image.LANCZOS).convert("RGBA")
    px = img.load()
    mask = Image.new("L", (mark_px, mark_px), 0)
    mp = mask.load()
    found = False
    for y in range(mark_px):
        for x in range(mark_px):
            r, g, b, a = px[x, y]
            if a > 128 and r > 200 and g > 200 and b > 200:
                mp[x, y] = a
                found = True
    if not found:
        return img.resize((size, size), Image.LANCZOS)
    glyph = Image.new("RGBA", (mark_px, mark_px), (255, 255, 255, 0))
    glyph.putalpha(mask)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    off = (size - mark_px) // 2
    out.paste(glyph, (off, off))
    return out


def glyph_mark(src):
    """The white mark alone, cropped, at a high resolution for downsampling.

    Notification small icons must be a monochrome silhouette on transparency:
    Android tints them, so the disc's colour (and any background) has to be
    dropped. Returns None when the source has no near-white mark.
    """
    work_px = 512
    img = src.resize((work_px, work_px), Image.LANCZOS).convert("RGBA")
    px = img.load()
    mask = Image.new("L", (work_px, work_px), 0)
    mp = mask.load()
    found = False
    for y in range(work_px):
        for x in range(work_px):
            r, g, b, a = px[x, y]
            if a > 128 and r > 200 and g > 200 and b > 200:
                mp[x, y] = a
                found = True
    if not found:
        return None
    glyph = Image.new("RGBA", (work_px, work_px), (255, 255, 255, 0))
    glyph.putalpha(mask)
    return glyph.crop(mask.getbbox())


def notification_icon(mark, size, inset=0.06):
    """Fit the cropped mark into a square status-bar icon with a small inset."""
    target = max(1, int(round(size * (1 - 2 * inset))))
    gw, gh = mark.size
    scale = min(target / gw, target / gh)
    nw = max(1, int(round(gw * scale)))
    nh = max(1, int(round(gh * scale)))
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.alpha_composite(mark.resize((nw, nh), Image.LANCZOS),
                        ((size - nw) // 2, (size - nh) // 2))
    return out


def write_text(text, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write(text)


def xml_escape(s):
    return (s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
             .replace("'", "\\'").replace('"', "&quot;"))


ADAPTIVE_XML = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background_gradient"/>
    <foreground android:drawable="@mipmap/ic_launcher_foreground"/>
    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />
</adaptive-icon>
"""

BACKGROUND_XML = """<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="%s" />
</shape>
"""

SPLASH_XML = """<?xml version="1.0" encoding="utf-8"?>
<!-- Android 12+ system splash icon: the brand mark inside the ~52% safe area. -->
<inset xmlns:android="http://schemas.android.com/apk/res/android"
    android:drawable="@drawable/server_brand"
    android:insetLeft="24%"
    android:insetTop="24%"
    android:insetRight="24%"
    android:insetBottom="24%" />
"""

# Redefines Theme.TMessages.Start in the app module's values-v31 so the brand's
# splash icon wins over the library's `splash_thecat`. Same name, same parent:
# only the icon changes. The library defines the theme in BOTH values-v31 and
# values-night-v29, and the night variant is a separate resource that resource
# resolution picks on a dark-mode device -- so overriding only the day variant
# leaves the cat splash on every night-mode phone. The night variant is written
# to values-night-v31 with the same icon, on the library's own dark background.
SPLASH_STYLE_XML = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.TMessages.Start" parent="Theme.AppCompat.Light">
        <item name="android:windowActionBar">false</item>
        <item name="android:windowNoTitle">true</item>
        <item name="android:actionBarStyle">@style/ActionBar.Transparent.TMessages.Start</item>
        <item name="android:colorBackground">@android:color/white</item>
        <item name="android:windowBackground">@android:color/white</item>
        <item name="android:windowContentOverlay">@null</item>
        <item name="android:colorPrimaryDark">#426482</item>
        <item name="android:colorPrimary">#527da3</item>
        <item name="android:navigationBarColor">#000000</item>
        <item name="android:textViewStyle">@style/MyTextViewStyle</item>
        <item name="android:forceDarkAllowed">false</item>
        <item name="android:windowSplashScreenAnimatedIcon">@drawable/splash_brand</item>
        <item name="android:windowSplashScreenAnimationDuration">@integer/splash_screen_duration</item>
        <item name="android:windowSplashScreenBackground">?android:windowBackground</item>
    </style>
</resources>
"""

SPLASH_STYLE_NIGHT_XML = """<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.TMessages.Start" parent="Theme.AppCompat.DayNight">
        <item name="android:windowActionBar">false</item>
        <item name="android:windowNoTitle">true</item>
        <item name="android:actionBarStyle">@style/ActionBar.Transparent.TMessages.Start</item>
        <item name="android:colorBackground">#1f2732</item>
        <item name="android:windowBackground">#1f2732</item>
        <item name="android:windowContentOverlay">@null</item>
        <item name="android:colorPrimaryDark">#1c242e</item>
        <item name="android:colorPrimary">#232d3a</item>
        <item name="android:navigationBarColor">#000000</item>
        <item name="android:forceDarkAllowed">false</item>
        <item name="android:windowSplashScreenAnimatedIcon">@drawable/splash_brand</item>
        <item name="android:windowSplashScreenAnimationDuration">@integer/splash_screen_duration</item>
        <item name="android:windowSplashScreenBackground">#1f2732</item>
        <!-- The night variant redefines the whole theme, so the font wiring has
             to be repeated here or dark-mode devices fall back to the system
             font on every plain TextView. -->
        <item name="android:textViewStyle">@style/MyTextViewStyle</item>
        <item name="android:fontFamily">@font/vazir</item>
    </style>
</resources>
"""


def main(pack_dir):
    pack_dir = os.path.abspath(pack_dir)
    with open(os.path.join(pack_dir, "brand.json"), encoding="utf-8") as f:
        info = json.load(f)
    color = info.get("color", "#7B61FF")
    src = load_source(pack_dir)
    out = os.path.join(pack_dir, "build", "res")

    for dens, scale in DENSITIES.items():
        base = os.path.join(out, "mipmap-" + dens)

        px = int(round(48 * scale))                      # 48dp legacy launcher
        # The legacy icon is shown as-is, with no mask and no background layer,
        # so a full-bleed disc reads as a zoomed-in circle that touches the
        # neighbour icons. Leave the same 12% margin the adaptive foreground
        # gets, so the disc sits inside its own tile on every launcher.
        icon = Image.new("RGBA", (px, px), (0, 0, 0, 0))
        legacy_px = int(round(px * 0.88))
        icon.paste(src.resize((legacy_px, legacy_px), Image.LANCZOS),
                   ((px - legacy_px) // 2, (px - legacy_px) // 2))
        write_png(icon, os.path.join(base, "ic_launcher.png"))
        write_png(icon, os.path.join(base, "ic_launcher_round.png"))

        fg_px = int(round(108 * scale))                  # 108dp adaptive foreground
        # The source is a disc that reaches its own edges. Pasted full-bleed into
        # the 108dp canvas, every launcher mask (circle, squircle, rounded square)
        # slices its edges off and the mark reads as zoomed-in. Scale the disc
        # down to 48% of the canvas -- comfortably inside the 66dp safe zone --
        # so the brand background shows around the mark instead of the disc
        # filling the whole mask.
        fg = Image.new("RGBA", (fg_px, fg_px), (0, 0, 0, 0))
        mark_px = int(round(fg_px * 0.48))
        fg.paste(src.resize((mark_px, mark_px), Image.LANCZOS),
                 ((fg_px - mark_px) // 2, (fg_px - mark_px) // 2))
        write_png(fg, os.path.join(base, "ic_launcher_foreground.png"))

        # Themed-icon silhouette: only the near-white mark, not the whole disc,
        # so a monochrome launcher shows the logo's glyph rather than a solid
        # blob. Alpha is the glyph's own; the disc's gradient is dropped.
        mono = glyph_silhouette(src, fg_px, mark_px)
        write_png(mono, os.path.join(base, "ic_launcher_monochrome.png"))

    # Status-bar notification icon: the white mark alone, no disc. Android tints
    # the small icon, so any background would become a solid blob. Overrides the
    # library's Telegram notification.png in the app module.
    mark = glyph_mark(src)
    if mark is not None:
        for dens, size_px in {"mdpi": 24, "hdpi": 36, "xhdpi": 48,
                              "xxhdpi": 72, "xxxhdpi": 96}.items():
            write_png(notification_icon(mark, size_px),
                      os.path.join(out, "drawable-" + dens, "notification.png"))

    write_text(ADAPTIVE_XML, os.path.join(out, "mipmap-anydpi-v26", "ic_launcher.xml"))
    write_text(ADAPTIVE_XML, os.path.join(out, "mipmap-anydpi-v26", "ic_launcher_round.xml"))
    write_text(BACKGROUND_XML % color,
               os.path.join(out, "drawable", "ic_launcher_background_gradient.xml"))

    write_png(src.resize((512, 512), Image.LANCZOS),
              os.path.join(out, "drawable-nodpi", "server_brand.png"))
    write_text(SPLASH_XML, os.path.join(out, "drawable", "splash_brand.xml"))
    write_text(SPLASH_STYLE_XML, os.path.join(out, "values-v31", "styles.xml"))
    write_text(SPLASH_STYLE_NIGHT_XML, os.path.join(out, "values-night-v31", "styles.xml"))
    # The library's night theme (values-night/styles.xml) carries the v31 splash
    # attributes, so AGP splits it into a night-v29 config. Without an override
    # there, Android 10-11 in dark mode resolves to the library's cat splash.
    write_text(SPLASH_STYLE_NIGHT_XML, os.path.join(out, "values-night-v29", "styles.xml"))

    show_cat_tab = "true" if info.get("show_cat_tab", True) else "false"
    write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
        '    <string name="AppName">%s</string>\n'
        '    <bool name="brand_show_cat_tab">%s</bool>\n'
        '    <bool name="brand_custom">true</bool>\n'
        "</resources>\n" % (xml_escape(info["name_en"]), show_cat_tab),
        os.path.join(out, "values", "strings.xml"),
    )
    # The library defines AppName in eleven locales ("The Cat", "کت"). Override
    # every one of them with the brand's own name rather than relying on a
    # fallback: resource resolution takes the device's locale over the default
    # `values/`, so leaving, say, the Russian one alone would show "The Cat" on
    # a Russian device. The Persian locale keeps the pack's Persian name.
    for locale in ("ar", "de", "es", "fa", "it", "ko", "nl", "pt-rBR", "ru", "uk"):
        name = info.get("name_fa", info["name_en"]) if locale == "fa" else info["name_en"]
        write_text(
            '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
            '    <string name="AppName">%s</string>\n'
            "</resources>\n" % xml_escape(name),
            os.path.join(out, "values-" + locale, "strings.xml"),
        )

    print("wrote %s" % out)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: brand-assets.py brands/<name>")
    main(sys.argv[1])
