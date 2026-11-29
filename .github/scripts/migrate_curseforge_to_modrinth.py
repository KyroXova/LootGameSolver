#!/usr/bin/env python3
"""Migrate existing CurseForge versions, changelogs, and description to Modrinth."""

from __future__ import annotations

import hashlib
import html
import io
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid
import zipfile
from html.parser import HTMLParser
from typing import Any

USER_AGENT = "KyroXova/LootGameSolver/migrate-curseforge-to-modrinth (https://github.com/KyroXova/LootGameSolver)"
CF_API_BASE = "https://api.curseforge.com/v1"
MR_API_BASE = "https://api.modrinth.com/v2"
GH_API_BASE = "https://api.github.com"

RELEASE_TYPE_MAP = {
    1: "release",
    2: "beta",
    3: "alpha",
}


class HtmlToMarkdown(HTMLParser):
    """Lightweight HTML-to-Markdown converter for CurseForge changelogs."""

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.parts: list[str] = []
        self._in_pre = False
        self._in_code = False
        self._list_depth = 0
        self._href: str | None = None
        self._link_text: list[str] = []

    def _emit(self, text: str) -> None:
        if self._href is not None:
            self._link_text.append(text)
        else:
            self.parts.append(text)

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        tag = tag.lower()
        attr_map = dict(attrs)
        if tag in ("h1", "h2", "h3", "h4", "h5", "h6"):
            level = int(tag[1])
            self._emit(f"\n\n{'#' * level} ")
        elif tag == "p":
            self._emit("\n\n")
        elif tag == "br":
            self._emit("\n")
        elif tag in ("ul", "ol"):
            self._list_depth += 1
            self._emit("\n")
        elif tag == "li":
            indent = "  " * max(0, self._list_depth - 1)
            self._emit(f"\n{indent}- ")
        elif tag == "pre":
            self._in_pre = True
            self._emit("\n\n```\n")
        elif tag == "code":
            if not self._in_pre:
                self._in_code = True
                self._emit("`")
        elif tag in ("strong", "b"):
            self._emit("**")
        elif tag in ("em", "i"):
            self._emit("*")
        elif tag == "a":
            self._href = attr_map.get("href") or ""
            self._link_text = []

    def handle_endtag(self, tag: str) -> None:
        tag = tag.lower()
        if tag in ("h1", "h2", "h3", "h4", "h5", "h6", "p"):
            self._emit("\n\n")
        elif tag in ("ul", "ol"):
            self._list_depth = max(0, self._list_depth - 1)
            self._emit("\n")
        elif tag == "pre":
            self._in_pre = False
            self._emit("\n```\n\n")
        elif tag == "code":
            if not self._in_pre and self._in_code:
                self._in_code = False
                self._emit("`")
        elif tag in ("strong", "b"):
            self._emit("**")
        elif tag in ("em", "i"):
            self._emit("*")
        elif tag == "a" and self._href is not None:
            text = "".join(self._link_text).strip() or self._href
            href = self._href
            self._href = None
            self._link_text = []
            self._emit(f"[{text}]({href})")

    def handle_data(self, data: str) -> None:
        self._emit(data)

    def markdown(self) -> str:
        raw = html.unescape("".join(self.parts))
        lines = [line.rstrip() for line in raw.splitlines()]
        cleaned = re.sub(r"\n{3,}", "\n\n", "\n".join(lines))
        return cleaned.strip()


def html_to_markdown(raw: str) -> str:
    """Convert CurseForge HTML changelog into clean Markdown if HTML tags exist."""
    if not raw or not raw.strip():
        return ""
    if not re.search(r"<[a-zA-Z/][^>]*>", raw):
        return raw.strip()
    parser = HtmlToMarkdown()
    parser.feed(raw)
    parser.close()
    return parser.markdown()


def http_json(
    url: str,
    *,
    method: str = "GET",
    headers: dict[str, str] | None = None,
    payload: Any = None,
) -> Any:
    """Perform an HTTP JSON request and decode the response."""
    req_headers = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    if headers:
        req_headers.update(headers)
    data: bytes | None = None
    if payload is not None:
        data = json.dumps(payload).encode("utf-8")
        req_headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=data, headers=req_headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            body = resp.read().decode("utf-8")
            return json.loads(body) if body else None
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"HTTP {exc.code} for {method} {url}: {detail}") from exc


def http_bytes(url: str, *, headers: dict[str, str] | None = None) -> bytes:
    """Download raw bytes from a URL."""
    req_headers = {"User-Agent": USER_AGENT}
    if headers:
        req_headers.update(headers)
    req = urllib.request.Request(url, headers=req_headers, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            return resp.read()
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"HTTP {exc.code} downloading {url}: {detail}") from exc


def fetch_cfwidget_files(cf_project_id: str) -> list[dict[str, Any]]:
    """Fetch CurseForge project files from the public CFWidget mirror."""
    resp = http_json(f"https://api.cfwidget.com/{cf_project_id}")
    raw_files = resp.get("files", []) if isinstance(resp, dict) else []
    type_map = {"release": 1, "beta": 2, "alpha": 3}
    normalized: list[dict[str, Any]] = []
    for item in raw_files:
        file_id = int(item["id"])
        file_name = item.get("name") or item.get("display") or f"file-{file_id}.jar"
        versions = item.get("versions") or ([item["version"]] if item.get("version") else [])
        normalized.append(
            {
                "id": file_id,
                "displayName": item.get("display") or file_name,
                "fileName": file_name,
                "releaseType": type_map.get(str(item.get("type", "release")).lower(), 1),
                "gameVersions": versions,
                "fileDate": item.get("uploaded_at", ""),
                "downloadUrl": f"https://edge.forgecdn.net/files/{file_id // 1000}/{file_id % 1000}/{urllib.parse.quote(file_name)}",
            }
        )
    normalized.sort(key=lambda entry: entry.get("fileDate", ""))
    return normalized


def fetch_curseforge_files(cf_project_id: str, cf_api_key: str) -> list[dict[str, Any]]:
    """Fetch all files for a CurseForge project in chronological order."""
    if not cf_api_key:
        return fetch_cfwidget_files(cf_project_id)
    headers = {"x-api-key": cf_api_key}
    files: list[dict[str, Any]] = []
    index = 0
    page_size = 50
    try:
        while True:
            url = f"{CF_API_BASE}/mods/{cf_project_id}/files?index={index}&pageSize={page_size}"
            resp = http_json(url, headers=headers)
            batch = resp.get("data", []) if isinstance(resp, dict) else []
            if not batch:
                break
            files.extend(batch)
            pagination = resp.get("pagination", {})
            total = pagination.get("totalCount", len(files))
            index += len(batch)
            if index >= total:
                break
        files.sort(key=lambda item: item.get("fileDate", ""))
        return files
    except RuntimeError as exc:
        if "HTTP 401" in str(exc) or "HTTP 403" in str(exc):
            print(f"CurseForge Core API unavailable ({exc}); falling back to CFWidget.", file=sys.stderr)
            return fetch_cfwidget_files(cf_project_id)
        raise


def fetch_curseforge_changelog(cf_project_id: str, file_id: int, cf_api_key: str) -> str:
    """Fetch and convert a CurseForge file changelog."""
    if not cf_api_key:
        return ""
    url = f"{CF_API_BASE}/mods/{cf_project_id}/files/{file_id}/changelog"
    try:
        resp = http_json(url, headers={"x-api-key": cf_api_key})
        raw = resp.get("data", "") if isinstance(resp, dict) else ""
        return html_to_markdown(raw)
    except RuntimeError:
        return ""


def fetch_github_releases(repo: str, gh_token: str | None) -> list[dict[str, Any]]:
    """Fetch GitHub releases as a fallback source for JARs or changelogs."""
    if not repo:
        return []
    headers: dict[str, str] = {}
    if gh_token:
        headers["Authorization"] = f"Bearer {gh_token}"
    try:
        data = http_json(f"{GH_API_BASE}/repos/{repo}/releases?per_page=100", headers=headers)
        return data if isinstance(data, list) else []
    except RuntimeError as exc:
        print(f"Warning: could not fetch GitHub releases: {exc}", file=sys.stderr)
        return []


def extract_version_number(cf_file: dict[str, Any]) -> str:
    """Derive a clean semantic version string from CurseForge file metadata."""
    file_name = cf_file.get("fileName", "")
    match = re.match(r"^lootgamesolver-(.+)\.jar$", file_name, re.IGNORECASE)
    if match:
        return match.group(1)
    display_name = (cf_file.get("displayName") or "").strip()
    match = re.search(r"(\d+\.\d+\.\d+(?:[-+._A-Za-z0-9]*)?)", display_name)
    if match:
        return match.group(1)
    return re.sub(r"\.jar$", "", file_name, flags=re.IGNORECASE) or str(cf_file["id"])


def extract_game_versions_and_loaders(cf_file: dict[str, Any]) -> tuple[list[str], list[str]]:
    """Map CurseForge gameVersions tags to Modrinth game_versions and loaders."""
    raw_versions = cf_file.get("gameVersions") or []
    mc_versions = [v for v in raw_versions if re.fullmatch(r"\d+\.\d+(?:\.\d+)?", v)]
    if not mc_versions:
        mc_versions = ["1.7.10"]
    loaders: list[str] = []
    lowered = {v.lower() for v in raw_versions}
    for loader in ("forge", "neoforge", "fabric", "quilt"):
        if loader in lowered:
            loaders.append(loader)
    if not loaders:
        loaders = ["forge"]
    return mc_versions, loaders


def extract_jar_changelog(jar_bytes: bytes) -> str:
    """Read META-INF/CHANGELOG.md from a mod JAR if present."""
    try:
        with zipfile.ZipFile(io.BytesIO(jar_bytes)) as zf:
            for name in ("META-INF/CHANGELOG.md", "CHANGELOG.md"):
                if name in zf.namelist():
                    return zf.read(name).decode("utf-8", errors="replace").strip()
    except zipfile.BadZipFile:
        return ""
    return ""


def find_repo_changelog(version_number: str) -> str:
    """Fall back to local changelog/*.md matching the version number."""
    changelog_dir = os.path.join(os.getcwd(), "changelog")
    if not os.path.isdir(changelog_dir):
        return ""
    candidates = [version_number]
    base_version = version_number.split("-", 1)[0]
    if base_version != version_number:
        candidates.append(base_version)
    entries = sorted(os.listdir(changelog_dir))
    for candidate in candidates:
        for entry in entries:
            if entry.endswith(f"_{candidate}.md") or entry == f"changelog_{candidate}.md":
                with open(os.path.join(changelog_dir, entry), encoding="utf-8") as fh:
                    return fh.read().strip()
    return ""


def download_file_bytes(
    cf_file: dict[str, Any],
    version_number: str,
    gh_releases: list[dict[str, Any]],
    gh_token: str | None,
) -> bytes:
    """Download the JAR from CurseForge or fall back to matching GitHub Release asset."""
    download_url = cf_file.get("downloadUrl")
    if download_url:
        return http_bytes(download_url)
    file_name = cf_file.get("fileName", "")
    gh_headers = {"Authorization": f"Bearer {gh_token}"} if gh_token else {}
    for release in gh_releases:
        for asset in release.get("assets", []):
            if asset.get("name", "") == file_name:
                return http_bytes(asset["browser_download_url"], headers=gh_headers)
    for release in gh_releases:
        if release.get("tag_name", "").lstrip("v") != version_number:
            continue
        binary_jars = [
            asset
            for asset in release.get("assets", [])
            if asset.get("name", "").endswith(".jar")
            and not asset.get("name", "").endswith(("-sources.jar", "-javadoc.jar", "-dev.jar"))
        ]
        if len(binary_jars) == 1:
            return http_bytes(binary_jars[0]["browser_download_url"], headers=gh_headers)
    raise RuntimeError(f"No downloadUrl on CurseForge and no matching GitHub asset for {file_name}")


def post_modrinth_version(
    auth_headers: dict[str, str],
    metadata: dict[str, Any],
    file_name: str,
    jar_bytes: bytes,
) -> dict[str, Any]:
    """Upload a version to Modrinth via multipart/form-data."""
    boundary = f"----ModrinthBoundary{uuid.uuid4().hex}"
    body = io.BytesIO()

    def write_part(name: str, content: bytes, *, filename: str | None = None, content_type: str | None = None) -> None:
        body.write(f"--{boundary}\r\n".encode("utf-8"))
        disposition = f'Content-Disposition: form-data; name="{name}"'
        if filename is not None:
            disposition += f'; filename="{filename}"'
        body.write(f"{disposition}\r\n".encode("utf-8"))
        if content_type is not None:
            body.write(f"Content-Type: {content_type}\r\n".encode("utf-8"))
        body.write(b"\r\n")
        body.write(content)
        body.write(b"\r\n")

    write_part("data", json.dumps(metadata).encode("utf-8"), content_type="application/json")
    write_part("file", jar_bytes, filename=file_name, content_type="application/java-archive")
    body.write(f"--{boundary}--\r\n".encode("utf-8"))

    req_headers = {
        "User-Agent": USER_AGENT,
        "Content-Type": f"multipart/form-data; boundary={boundary}",
        **auth_headers,
    }
    req = urllib.request.Request(
        f"{MR_API_BASE}/version",
        data=body.getvalue(),
        headers=req_headers,
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"Modrinth version upload failed ({exc.code}): {detail}") from exc


def sync_project_description(
    mr_project_id: str,
    auth_headers: dict[str, str],
    description_path: str,
    dry_run: bool,
) -> None:
    """Sync the Markdown project body to Modrinth."""
    if not description_path or not os.path.isfile(description_path):
        return
    with open(description_path, encoding="utf-8") as fh:
        body_text = fh.read().strip()
    if not body_text:
        return
    if dry_run:
        print(f"[DRY RUN] Would update Modrinth project {mr_project_id} body from {description_path}")
        return
    http_json(
        f"{MR_API_BASE}/project/{mr_project_id}",
        method="PATCH",
        headers=auth_headers,
        payload={"body": body_text},
    )
    print(f"Synced Modrinth project description from {description_path}")


def main() -> int:
    """Run the CurseForge -> Modrinth migration."""
    cf_api_key = os.environ.get("CURSEFORGE_API_KEY", "").strip()
    mr_token = os.environ.get("MODRINTH_TOKEN", "").strip()
    cf_project_id = os.environ.get("CURSEFORGE_PROJECT_ID", "1654587").strip()
    mr_slug_or_id = os.environ.get("MODRINTH_PROJECT", "lootgamesolver").strip()
    description_path = os.environ.get("DESCRIPTION_FILE", "Curseforge-desc.md").strip()
    gh_repo = os.environ.get("GITHUB_REPOSITORY", "KyroXova/LootGameSolver").strip()
    gh_token = os.environ.get("GITHUB_TOKEN", "").strip() or None
    dry_run = os.environ.get("DRY_RUN", "false").lower() == "true"

    if not mr_token:
        print("Missing MODRINTH_TOKEN", file=sys.stderr)
        return 1

    mr_headers = {"Authorization": mr_token}
    mr_project = http_json(f"{MR_API_BASE}/project/{urllib.parse.quote(mr_slug_or_id)}", headers=mr_headers)
    mr_project_id = mr_project["id"]
    print(f"Resolved Modrinth project '{mr_slug_or_id}' -> ID '{mr_project_id}' (status={mr_project.get('status')})")

    existing_versions = http_json(f"{MR_API_BASE}/project/{mr_project_id}/version", headers=mr_headers) or []
    existing_numbers = {v.get("version_number") for v in existing_versions}
    existing_sha512s = {
        f.get("hashes", {}).get("sha512")
        for v in existing_versions
        for f in v.get("files", [])
        if f.get("hashes", {}).get("sha512")
    }

    cf_files = fetch_curseforge_files(cf_project_id, cf_api_key)
    print(f"Found {len(cf_files)} CurseForge files on project {cf_project_id}")
    if not cf_files:
        sync_project_description(mr_project_id, mr_headers, description_path, dry_run)
        return 0

    gh_releases = fetch_github_releases(gh_repo, gh_token)
    latest_release_id = max(
        (f["id"] for f in cf_files if f.get("releaseType", 1) == 1),
        default=cf_files[-1]["id"],
    )

    uploaded = 0
    skipped = 0
    for cf_file in cf_files:
        version_number = extract_version_number(cf_file)
        file_name = cf_file.get("fileName") or f"lootgamesolver-{version_number}.jar"
        if version_number in existing_numbers:
            print(f"Skipping {file_name} (version {version_number} already on Modrinth)")
            skipped += 1
            continue

        jar_bytes = download_file_bytes(cf_file, version_number, gh_releases, gh_token)
        sha512 = hashlib.sha512(jar_bytes).hexdigest()
        if sha512 in existing_sha512s:
            print(f"Skipping {file_name} (matching SHA-512 already on Modrinth)")
            skipped += 1
            continue

        changelog = fetch_curseforge_changelog(cf_project_id, cf_file["id"], cf_api_key)
        if not changelog:
            changelog = extract_jar_changelog(jar_bytes) or find_repo_changelog(version_number)
        if not changelog:
            changelog = f"Release {version_number}"

        game_versions, loaders = extract_game_versions_and_loaders(cf_file)
        version_type = RELEASE_TYPE_MAP.get(cf_file.get("releaseType", 1), "release")
        metadata = {
            "project_id": mr_project_id,
            "name": (cf_file.get("displayName") or f"LootGameSolver {version_number}").strip(),
            "version_number": version_number,
            "changelog": changelog,
            "dependencies": [],
            "game_versions": game_versions,
            "version_type": version_type,
            "loaders": loaders,
            "featured": cf_file["id"] == latest_release_id,
            "status": "listed",
            "file_parts": ["file"],
            "primary_file": "file",
        }
        if dry_run:
            print(f"[DRY RUN] Would upload {file_name} as {version_number} ({version_type}, {game_versions}, {loaders})")
            uploaded += 1
            continue

        created = post_modrinth_version(mr_headers, metadata, file_name, jar_bytes)
        print(f"Uploaded {file_name} -> Modrinth version {created.get('id')} ({version_number})")
        existing_numbers.add(version_number)
        existing_sha512s.add(sha512)
        uploaded += 1

    sync_project_description(mr_project_id, mr_headers, description_path, dry_run)
    print(f"Migration complete: uploaded={uploaded}, skipped={skipped}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
