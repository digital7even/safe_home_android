"""Versionshinweise eines Releases aus CHANGELOG.md – alles seit der zuletzt veröffentlichten Version."""
import re


def vkey(v: str) -> tuple:
    return tuple(int(x) for x in v.split("."))


def released(tags: list[str]) -> list[str]:
    """Versionsnummern der Releases (ohne „v“), aufsteigend."""
    return sorted({t.lstrip("v") for t in tags if re.fullmatch(r"v?\d+\.\d+\.\d+", t)}, key=vkey)


def build(changelog: str, version: str, tags: list[str], repo: str) -> tuple[str, str] | None:
    """(Name, Text) des Releases – None, wenn die Version nicht im Changelog steht."""
    found = [
        (m[1], m[2].strip(), m[3].strip())
        for m in re.finditer(r"^## (\d+\.\d+\.\d+)\b[ \t]*[–-]?[ \t]*(.*?)$(.*?)(?=^## |\Z)", changelog, re.S | re.M)
    ]
    last = max((v for v in released(tags) if vkey(v) < vkey(version)), key=vkey, default=None)
    parts = [s for s in found if vkey(s[0]) <= vkey(version) and (s[0] == version or (last and vkey(s[0]) > vkey(last)))]
    if not parts or parts[0][0] != version:
        return None
    name = f"Safe Home {version}" + (f" – {parts[0][1]}" if parts[0][1] else "")
    if len(parts) == 1:
        body = parts[0][2]
    else:
        body = "\n\n".join(f"## {v}" + (f" – {t}" if t else "") + f"\n\n{b}" for v, t, b in parts)
    body = body.replace("### ", "#### ")
    body += (
        "\n\n---\n\n"
        f"**Installation:** `SafeHome-{version}.apk` herunterladen, auf dem Handy öffnen und die Installation erlauben. "
        "Ein Update lässt sich direkt über die installierte Version spielen – deine Anmeldung und Einstellungen bleiben erhalten.\n\n"
        f"Alle Änderungen: [CHANGELOG.md](https://github.com/{repo}/blob/main/CHANGELOG.md)"
    )
    return name, body
