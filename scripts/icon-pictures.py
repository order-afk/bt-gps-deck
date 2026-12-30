#!/usr/bin/env python3
"""Writes the icons of the three apps as SVG into docs/pictures, from the very files that Android draws them from.

    scripts/icon-pictures.py

One picture for each app, and `icons.svg` with all of them in the sizes and shapes in which a launcher shows them.
"""
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).parent.parent
ANDROID = "{http://schemas.android.com/apk/res/android}"
APPS = ("deck", "phone", "radio")
# Of the 108 dp of an adaptive icon the launcher shows the 72 in the middle, cut to a shape of its own.
SHAPES = {
    "rounded": '<rect x="18" y="18" width="72" height="72" rx="20"/>',
    "round": '<circle cx="54" cy="54" r="36"/>',
}


def color(android):
    """#AARRGGBB, and all of ours are opaque."""
    assert len(android) == 9 and android.upper().startswith("#FF"), android
    return "#" + android[3:]


def layer(app, name, tint=None):
    vector = ET.parse(ROOT / app / f"src/main/res/drawable/ic_launcher_{name}.xml").getroot()
    known = {"pathData", "fillColor", "fillType", "strokeColor", "strokeWidth", "strokeLineCap", "strokeLineJoin"}
    paths = []
    for path in vector:
        values = {key.removeprefix(ANDROID): value for key, value in path.attrib.items()}
        assert path.tag == "path" and values.keys() <= known, f"{app} {name}: not known here, {path.tag} {values.keys() - known}"
        fill = tint or color(values["fillColor"]) if "fillColor" in values else "none"
        svg = f'<path d="{values["pathData"]}" fill="{fill}"'
        if values.get("fillType") == "evenOdd":
            svg += ' fill-rule="evenodd"'
        if "strokeColor" in values:
            svg += (f' stroke="{tint or color(values["strokeColor"])}" stroke-width="{values["strokeWidth"]}"'
                    f' stroke-linecap="{values["strokeLineCap"]}" stroke-linejoin="{values["strokeLineJoin"]}"')
        paths.append(svg + "/>")
    return "".join(paths)


def icon(app, shape):
    return f'<g clip-path="url(#{shape})">{layer(app, "background")}{layer(app, "foreground")}</g>'


def themed(app):
    """In the two colors that Android takes from the wallpaper, here just examples."""
    return f'<g clip-path="url(#round)"><rect width="108" height="108" fill="#D3E3DF"/>{layer(app, "monochrome", "#1C4A43")}</g>'


def clips():
    return "<defs>" + "".join(f'<clipPath id="{name}">{shape}</clipPath>' for name, shape in SHAPES.items()) + "</defs>"


def sheet():
    placed = []
    for row, app in enumerate(APPS):
        left = 24
        for size, drawn in ((144, icon(app, "rounded")), (144, icon(app, "round")), (48, icon(app, "round")),
                            (24, icon(app, "round")), (72, themed(app))):
            top = 24 + row * 168 + (144 - size) / 2
            placed.append(f'<svg x="{left}" y="{top}" width="{size}" height="{size}" viewBox="18 18 72 72">{drawn}</svg>')
            left += size + 32
    width, height = left - 32 + 24, 24 + len(APPS) * 168
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">'
            f'{clips()}<rect width="{width}" height="{height}" fill="#F4F6F6"/>{"".join(placed)}</svg>\n')


def main():
    pictures = ROOT / "docs/pictures"
    pictures.mkdir(parents=True, exist_ok=True)
    for app in APPS:
        (pictures / f"icon-{app}.svg").write_text(
            f'<svg xmlns="http://www.w3.org/2000/svg" width="96" height="96" viewBox="18 18 72 72">{clips()}{icon(app, "rounded")}</svg>\n')
    (pictures / "icons.svg").write_text(sheet())


if __name__ == "__main__":
    main()
