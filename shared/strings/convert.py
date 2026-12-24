"""Builds the iOS string catalog from the Android translations. Standard library only.

    python shared/strings/convert.py

Edit the Android files and run this again; never edit the catalog by hand. CI checks that it is up to date.
Texts that only iOS has are in ios.json, under their English wording. Languages missing there show English.
Stops when a language misses a text or its placeholders differ from English. Missing plural forms are
only listed, because they need a translator; `other` is used for them.

A plural is used in Swift as `String.localizedStringWithFormat(NSLocalizedString("runs_count", comment: ""), count)`.
"""
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ANDROID = ROOT / "app/src/main/res"
IOS_ONLY = ROOT / "shared/strings/ios.json"
CATALOG = ROOT / "ios/App/Resources/Localizable.xcstrings"

# Android folder suffix -> iOS language, where they differ
LANGUAGES = {"": "en", "in": "id", "pt-rBR": "pt-BR", "pt-rPT": "pt-PT", "zh-rCN": "zh-Hans", "zh-rTW": "zh-Hant"}
OLD_HEBREW = "iw"  # same content as "he"

PLACEHOLDER = re.compile(r"%(\d+\$)?([sd])(?![a-z])")
ESCAPES = {"n": "\n", "t": "\t"}
# CLDR plural forms of the languages that need more than "one" and "other"
SLAVIC = {"one", "few", "many", "other"}
PLURAL_FORMS = {
    "ar": {"zero", "one", "two", "few", "many", "other"}, "cy": {"zero", "one", "two", "few", "many", "other"},
    "cs": SLAVIC, "sk": SLAVIC, "pl": SLAVIC, "ru": SLAVIC, "uk": SLAVIC,
    "sl": {"one", "two", "few", "other"}, "he": {"one", "two", "other"},
    "hr": {"one", "few", "other"}, "sr": {"one", "few", "other"}, "ro": {"one", "few", "other"},
    **{code: {"one", "many", "other"} for code in ("ca", "es", "fr", "it", "pt-BR", "pt-PT")},
    **{code: {"other"} for code in ("id", "ja", "ko", "ms", "th", "vi", "zh-Hans", "zh-Hant")},
}


def android_text(element):
    """The text as Android shows it."""
    if len(element):
        sys.exit(f"{element.get('name')}: markup inside a text is not supported")
    parts = re.split(r'(\\u[0-9a-fA-F]{4}|\\.|")', (element.text or "").strip())
    text, quoted = "", False
    for part in parts:
        if part == '"':
            quoted = not quoted
        elif part.startswith("\\u"):
            text += chr(int(part[2:], 16))
        elif part.startswith("\\"):
            text += ESCAPES.get(part[1], part[1])
        else:
            text += part if quoted else re.sub(r"\s+", " ", part)
    return text


def ios_text(text):
    """Swaps the placeholders. A plain % has to be doubled, but only in a text that is used as a format."""
    if not PLACEHOLDER.search(text):
        return text
    pieces, position = [], 0
    for match in PLACEHOLDER.finditer(text):
        pieces.append(text[position:match.start()].replace("%%", "%").replace("%", "%%"))
        pieces.append(f"%{match[1] or ''}{'@' if match[2] == 's' else 'lld'}")
        position = match.end()
    pieces.append(text[position:].replace("%%", "%").replace("%", "%%"))
    return "".join(pieces)


def placeholders(text):
    return sorted(match[0] for match in PLACEHOLDER.finditer(text))


def read(folder):
    root = ET.parse(folder / "strings.xml").getroot()
    texts = {element.get("name"): element for element in root.iter("string")}
    plurals = {
        element.get("name"): {item.get("quantity"): android_text(item) for item in element.iter("item")}
        for element in root.iter("plurals")
    }
    fixed = {name for name, element in texts.items() if element.get("translatable") == "false"}
    return {name: android_text(element) for name, element in texts.items()}, plurals, fixed


def unit(text):
    return {"stringUnit": {"state": "translated", "value": ios_text(text)}}


def self_check():
    def shown(xml):
        return android_text(ET.fromstring(f"<string>{xml}</string>"))

    assert shown(r"\"It\'s\"  a\n  b &amp; \u0041") == "\"It's\" a\n b & A"
    assert shown('"  kept  "') == "  kept  "
    assert ios_text("%2$s at %1$d%") == "%2$@ at %1$lld%%"
    assert ios_text("100% offline") == "100% offline"


def main():
    self_check()
    folders = {path.parent.name[len("values"):].lstrip("-"): path.parent for path in ANDROID.glob("values*/strings.xml")}
    if read(folders.pop(OLD_HEBREW)) != read(folders["he"]):
        sys.exit("values-iw and values-he differ; Android shows one or the other, depending on its version")

    english, english_plurals, fixed = read(folders[""])
    entries = {name: {"extractionState": "manual", "localizations": {}} for name in {**english, **english_plurals}}
    # The gift for Christmas only contains the Hungarian texts, so it needs the names that are never translated too
    for name in fixed:
        entries[name]["localizations"]["hu"] = unit(english[name])

    problems, gaps = [], []
    for suffix, folder in sorted(folders.items()):
        language = LANGUAGES.get(suffix, suffix)
        texts, plurals, _ = read(folder)
        for name, source in english.items():
            if name in fixed and language != "en":
                continue
            if not texts.get(name):
                problems.append(f"{language}: {name} is missing")
            elif placeholders(texts[name]) != placeholders(source):
                problems.append(f"{language}: {name} has other placeholders than English")
            else:
                entries[name]["localizations"][language] = unit(texts[name])
        for name in english_plurals:
            forms = plurals.get(name, {})
            if "other" not in forms:
                problems.append(f"{language}: {name} has no form for 'other'")
                continue
            if any(placeholders(form) not in ([], ["%d"]) for form in forms.values()) or placeholders(forms["other"]) != ["%d"]:
                problems.append(f"{language}: {name} has unexpected placeholders")
            missing = PLURAL_FORMS.get(language, {"one", "other"}) - forms.keys()
            if missing:
                gaps.append(f"{language}: {name} has no form for {', '.join(sorted(missing))}")
            entries[name]["localizations"][language] = {
                "variations": {"plural": {quantity: unit(form) for quantity, form in forms.items()}}
            }
    for source, translations in json.loads(IOS_ONLY.read_text(encoding="utf-8")).items():
        if source in entries or PLACEHOLDER.search(source) or "hu" not in translations:
            problems.append(f"ios.json: {source} is also an Android name, has a placeholder or has no Hungarian text")
        entries[source] = {
            "extractionState": "manual",
            "localizations": {code: unit(text) for code, text in {"en": source, **translations}.items()},
        }
    if problems:
        sys.exit("\n".join(problems))

    catalog = {"sourceLanguage": "en", "strings": entries, "version": "1.0"}
    text = json.dumps(catalog, ensure_ascii=False, indent=1, separators=(",", " : "), sort_keys=True)
    CATALOG.write_bytes((text + "\n").encode("utf-8"))
    print("\n".join(gaps))
    print(f"{len(english)} texts, {len(english_plurals)} plurals, {len(folders)} languages, {len(gaps)} missing plural forms")


if __name__ == "__main__":
    main()
