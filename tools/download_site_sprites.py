#!/usr/bin/env python3
"""
Download full-body character sprites from the Wuthering Waves wiki for the
website's character slideshow.

The wiki keeps a full-body illustration for each released Resonator under the
file name "<Name> Full Sprite.png".  The website copies those into `site/mall/`
as `<Name>_Full_Sprite.webp`, downscaled to 1000px wide, and lists them in
`site/mall/sprites.json` so the home page slideshow picks up new characters
without a manual HTML edit.  Entries are ordered newest first by the wiki's
release date, so new characters load before older ones.  The scheduled workflow
runs this script after the calculator refresh, so a newly published sprite
reaches GitHub Pages on the next run with no app or site release.

Idempotent: existing files are skipped unless --force is passed.  The manifest is
rewritten only when its contents change.

Usage:
    python3 tools/download_site_sprites.py            # download what is missing
    python3 tools/download_site_sprites.py --check    # report only
    python3 tools/download_site_sprites.py --force    # re-download everything
"""

from __future__ import annotations

import argparse
import datetime
import json
import re
import sys
import time
import urllib.parse
import urllib.request
from io import BytesIO
from pathlib import Path

API = "https://wutheringwaves.wiki.gg/api.php"
USER_AGENT = "WuWaConfig-site-sprite-downloader/1.0 (on-device config tool)"
OUTPUT_DIR = Path("site/mall")
MANIFEST = OUTPUT_DIR / "sprites.json"
SITE_INDEX = Path("site/index.html")

MAX_WIDTH = 1000
WEBP_QUALITY = 82
BATCH = 20

RESONATOR_CATEGORY = "Resonators"
SPRITE_TEMPLATE = "{name} Full Sprite.png"
SPRITE_SUFFIX = "_Full_Sprite.webp"

ELEMENTS = {"aero", "electro", "fusion", "glacio", "havoc", "spectro"}
ATTRIBUTE_RE = re.compile(r"\|\s*attribute\s*=\s*([^\n|]+)", re.IGNORECASE)
RELEASE_DATE_RE = re.compile(r"\|\s*releaseDate\s*=\s*([^\n|]+)", re.IGNORECASE)
FILENAME_SAFE = re.compile(r"[^A-Za-z0-9._-]+")
PRELOAD_RE = re.compile(
    r'(<link as="image" fetchpriority="high" href=")mall/[^"]+(" onerror="this\.remove\(\)" rel="preload"/>)'
)


def api(params: dict) -> dict:
    query = urllib.parse.urlencode({**params, "format": "json", "formatversion": "2"})
    request = urllib.request.Request(f"{API}?{query}", headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(request, timeout=60) as response:
        return json.load(response)


def category_members(category: str) -> list[str]:
    """Every non-subcategory member of a category, following pagination."""
    members: list[str] = []
    continue_from = None
    while True:
        params = {
            "action": "query",
            "list": "categorymembers",
            "cmtitle": f"Category:{category}",
            "cmlimit": "500",
            "cmnamespace": "0",
        }
        if continue_from:
            params["cmcontinue"] = continue_from
        data = api(params)
        for member in data["query"]["categorymembers"]:
            if not member["title"].startswith("Category:"):
                members.append(member["title"])
        continue_from = data.get("continue", {}).get("cmcontinue")
        if not continue_from:
            break
    return members


def image_urls(file_names: list[str]) -> dict[str, str]:
    """Map wiki file name -> direct CDN URL, in batches."""
    urls: dict[str, str] = {}
    pending = list(file_names)
    while pending:
        batch, pending = pending[:BATCH], pending[BATCH:]
        data = api(
            {
                "action": "query",
                "prop": "imageinfo",
                "iiprop": "url",
                "titles": "|".join(f"File:{name}" for name in batch),
            }
        )
        for page in data["query"]["pages"]:
            info = page.get("imageinfo")
            if info:
                urls[page["title"].removeprefix("File:")] = info[0]["url"]
        time.sleep(0.2)
    return urls


def page_metadata(titles: list[str]) -> dict[str, dict[str, str]]:
    """Map resonator page title -> element and ISO release date from its infobox."""
    metadata: dict[str, dict[str, str]] = {}
    pending = list(titles)
    while pending:
        batch, pending = pending[:BATCH], pending[BATCH:]
        data = api(
            {
                "action": "query",
                "prop": "revisions",
                "rvprop": "content",
                "rvslots": "main",
                "titles": "|".join(batch),
            }
        )
        for page in data["query"]["pages"]:
            revisions = page.get("revisions") or []
            if not revisions:
                continue
            content = revisions[0].get("slots", {}).get("main", {}).get("content", "")
            meta: dict[str, str] = {}
            attribute = ATTRIBUTE_RE.search(content)
            if attribute:
                element = attribute.group(1).strip().lower()
                if element in ELEMENTS:
                    meta["el"] = element
            released = RELEASE_DATE_RE.search(content)
            if released:
                raw_date = released.group(1).strip()
                try:
                    meta["releaseDate"] = datetime.date.fromisoformat(raw_date).isoformat()
                except ValueError:
                    pass
            if meta:
                metadata[page["title"]] = meta
        time.sleep(0.2)
    return metadata


def site_filename(name: str) -> str:
    """The site asset filename for a resonator page title.

    Matches the existing hand-curated files: spaces and colons become
    underscores while case is preserved (`Yangyang: Xuanling` ->
    `Yangyang_Xuanling_Full_Sprite.webp`).
    """
    stem = FILENAME_SAFE.sub("_", name.strip()).strip("_")
    return f"{stem}{SPRITE_SUFFIX}"


def download(url: str, destination: Path) -> bool:
    """Fetch one sprite, downscale to MAX_WIDTH, and write it as WebP."""
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(request, timeout=90) as response:
            raw = response.read()
        from PIL import Image

        with Image.open(BytesIO(raw)) as image:
            image = image.convert("RGBA")
            if image.width != MAX_WIDTH:
                height = max(1, round(image.height * MAX_WIDTH / image.width))
                image = image.resize((MAX_WIDTH, height), Image.LANCZOS)
            destination.parent.mkdir(parents=True, exist_ok=True)
            image.save(destination, "WEBP", quality=WEBP_QUALITY, method=6)
        return True
    except Exception as error:  # noqa: BLE001 - a failed image must not stop the run
        print(f"    ! {destination.name}: {error}")
        return False


def load_existing_manifest() -> dict[str, dict]:
    """Load existing entries keyed by image path, if a manifest is present."""
    if not MANIFEST.exists():
        return {}
    try:
        entries = json.loads(MANIFEST.read_text(encoding="utf-8"))
    except Exception:  # noqa: BLE001 - a broken manifest is just regenerated
        return {}
    if not isinstance(entries, list):
        return {}
    result: dict[str, dict] = {}
    for entry in entries:
        if isinstance(entry, dict) and isinstance(entry.get("img"), str):
            result[entry["img"]] = entry
    return result


def sorted_entries(entries: list[dict]) -> list[dict]:
    """Newest characters first (wiki release date descending), then by name.

    The slideshow probes lazily in list order, so putting new releases at the
    front means they load and appear first after a wiki update, while older
    characters follow.
    """

    def sort_key(entry: dict) -> tuple[int, str]:
        raw = str(entry.get("releaseDate") or "")
        try:
            ordinal = datetime.date.fromisoformat(raw).toordinal()
        except ValueError:
            ordinal = 0
        return (-ordinal, str(entry.get("name", "")).casefold())

    return sorted(entries, key=sort_key)


def updated_index_html(
    html: str,
    first_img: str | None,
) -> str:
    """Point the preload hint at the first manifest sprite."""
    if not first_img:
        return html
    return PRELOAD_RE.sub(lambda match: f"{match.group(1)}{first_img}{match.group(2)}", html, count=1)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="report only, download nothing")
    parser.add_argument("--force", action="store_true", help="re-download even if present")
    args = parser.parse_args()

    if not args.check:
        OUTPUT_DIR.mkdir(parents=True, exist_ok=True)

    try:
        roster = category_members(RESONATOR_CATEGORY)
    except Exception as error:  # noqa: BLE001
        print(f"Could not read Category:{RESONATOR_CATEGORY}: {error}", file=sys.stderr)
        return 1

    # The category includes the generic "Resonator" page on some mirrors; it has
    # no sprite file and is skipped naturally by the URL lookup.
    roster = sorted(name for name in roster if name != "Resonator")
    print(f"Category:{RESONATOR_CATEGORY}: {len(roster)} entries")

    wanted = [SPRITE_TEMPLATE.format(name=name) for name in roster]
    try:
        urls = image_urls(wanted)
        metadata = page_metadata(roster)
    except Exception as error:  # noqa: BLE001
        print(f"Could not resolve sprite URLs or metadata: {error}", file=sys.stderr)
        return 1

    # Normalize lookup keys: the API may return underscores in file titles.
    urls_by_norm = {key.replace("_", " "): value for key, value in urls.items()}

    downloaded = skipped = failed = 0
    missing: list[str] = []
    entries_by_img = load_existing_manifest()

    # Drop old entries whose files disappeared from the site tree.
    entries_by_img = {
        img: entry for img, entry in entries_by_img.items() if (Path("site") / img).exists()
    }

    for name in roster:
        file_name = SPRITE_TEMPLATE.format(name=name)
        url = urls.get(file_name) or urls_by_norm.get(file_name.replace("_", " "))
        destination = OUTPUT_DIR / site_filename(name)

        if url is not None:
            if destination.exists() and not args.force:
                skipped += 1
            elif args.check:
                downloaded += 1
            elif download(url, destination):
                downloaded += 1
            else:
                failed += 1
        elif destination.exists():
            skipped += 1
        else:
            missing.append(file_name)
            continue

        if destination.exists() or (args.check and url is not None):
            # In --check mode, include the entry a real run would download.
            meta = metadata.get(name, {})
            entry = {
                "img": f"mall/{destination.name}",
                "name": name,
                "el": meta.get("el", "spectro"),
            }
            if meta.get("releaseDate"):
                entry["releaseDate"] = meta["releaseDate"]
            entries_by_img[f"mall/{destination.name}"] = entry

    entries = sorted_entries(list(entries_by_img.values()))
    manifest_text = json.dumps(entries, ensure_ascii=False, indent=2) + "\n"
    current_text = MANIFEST.read_text(encoding="utf-8") if MANIFEST.exists() else None
    manifest_changed = current_text != manifest_text
    if manifest_changed and not args.check:
        MANIFEST.write_text(manifest_text, encoding="utf-8")

    index_text = SITE_INDEX.read_text(encoding="utf-8") if SITE_INDEX.exists() else ""
    first_img = entries[0]["img"] if entries else None
    updated_index = updated_index_html(index_text, first_img)
    preload_changed = updated_index != index_text
    if preload_changed and not args.check:
        SITE_INDEX.write_text(updated_index, encoding="utf-8")

    print()
    if args.check:
        print(f"Would download: {downloaded}  Already present: {skipped}")
    else:
        print(f"Downloaded: {downloaded}  Skipped: {skipped}  Failed: {failed}")
    print(f"Manifest: {'updated' if manifest_changed else 'unchanged'} ({len(entries)} sprites)")
    print(f"Preload hint: {'updated' if preload_changed else 'unchanged'} ({first_img or 'none'})")

    if missing:
        print(f"No wiki sprite found for {len(missing)} entry/entries, e.g.:")
        for name in missing[:10]:
            print(f"  - {name}")

    return 0 if failed == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
