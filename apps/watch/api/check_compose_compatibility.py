#!/usr/bin/env python3
"""Compare the Compose viewer contract with the numbered 0.2.0 baseline."""

import difflib
import json
import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parents[3]
CONTRACT = Path(__file__).with_name("openapi.json")
BASELINE = "a0029edf90f6495a945b9267f0cc1e9ba6063ef3"
BASELINE_CONTRACT = "packages/api-contract/openapi.json"
VIEWER_PATHS = (
    "/api/v1/server/info",
    "/api/v1/auth/login",
    "/api/v1/auth/session",
    "/api/v1/auth/logout",
    "/api/v1/catalog/browse",
    "/api/v1/catalog/facets",
    "/api/v1/catalog/filters",
    "/api/v1/catalog/home",
    "/api/v1/catalog/episodes",
    "/api/v1/releases",
    "/api/v1/catalog/recommendations",
    "/api/v1/works/{id}",
    "/api/v1/works/{id}/state",
    "/api/v1/works/{id}/watched",
    "/api/v1/artwork/{id}",
    "/api/v1/works/{id}/media",
    "/api/v1/media/{id}/content",
)
SCHEMA_PREFIX = "#/components/schemas/"


def normalize(value):
    if isinstance(value, list):
        return [normalize(item) for item in value]
    if not isinstance(value, dict):
        return value

    schema = {key: normalize(item) for key, item in value.items() if key != "nullable"}
    if set(schema) == {"allOf"} and len(schema["allOf"]) == 1:
        schema = schema["allOf"][0]
    if value.get("nullable"):
        if "type" in schema:
            schema["type"] = [schema["type"], "null"]
            if "enum" in schema:
                schema["enum"].append(None)
        else:
            schema = {"anyOf": [schema, {"type": "null"}]}
    return schema


def references(value):
    if isinstance(value, list):
        for item in value:
            yield from references(item)
    if isinstance(value, dict):
        ref = value.get("$ref")
        if isinstance(ref, str) and ref.startswith(SCHEMA_PREFIX):
            yield ref.removeprefix(SCHEMA_PREFIX)
        for item in value.values():
            yield from references(item)


def viewer_contract(document):
    paths = {path: normalize(document["paths"][path]) for path in VIEWER_PATHS}
    schemas = {}
    pending = set(references(paths))
    while pending:
        name = pending.pop()
        schema = normalize(document["components"]["schemas"][name])
        if name == "LoginRequest":
            # The current contract names the original inline alternatives for Kotlin generation.
            schema["oneOf"] = [
                normalize(document["components"]["schemas"][choice["$ref"].removeprefix(SCHEMA_PREFIX)])
                if set(choice) == {"$ref"} and choice["$ref"] in {
                    SCHEMA_PREFIX + "EmailLogin", SCHEMA_PREFIX + "AccountLogin"
                } else choice
                for choice in schema["oneOf"]
            ]
        schemas[name] = schema
        pending.update(set(references(schema)) - schemas.keys())

    # 0.2.0 clients don't send this header. The disposable fixture checks both shapes.
    parameters = paths["/api/v1/catalog/browse"]["get"]["parameters"]
    reviewed_header = {
        "name": "Prefer",
        "in": "header",
        "description": "Send include=installment-banner to include banner in installment summaries.",
        "schema": {"type": "string"},
    }
    matched_alias_header = {
        **reviewed_header,
        "description": "Send include=installment-banner for installment artwork or include=matched-alias for the alternate title that matched the query.",
    }
    for preference in (reviewed_header, matched_alias_header):
        if preference in parameters:
            parameters.remove(preference)
    entry = schemas["CatalogEntry"]
    if "matchedAlias" not in entry["required"]:
        entry["properties"].pop("matchedAlias", None)
    # Compose requests facet counts/labels, not the opt-in directory timestamps.
    facet_parameters = paths["/api/v1/catalog/facets"]["get"]["parameters"]
    directory_sort = {
        "name": "sort",
        "in": "query",
        "description": "Request entity creation timestamps for clients that display recently added directory entries.",
        "schema": {"type": "string", "enum": ["added-desc"]},
    }
    if directory_sort in facet_parameters:
        facet_parameters.remove(directory_sort)
    facet_option = schemas["FacetOption"]
    if "entityCreatedAt" not in facet_option["required"]:
        facet_option["properties"].pop("entityCreatedAt", None)
    contextual = {
        "name": "Prefer",
        "in": "header",
        "description": "Send include=contextual-catalog to include contextual planet and entity metadata.",
        "schema": {"type": "string"},
    }
    # The disposable HTTP fixture verifies both negotiated shapes.
    for path in ("/api/v1/catalog/filters", "/api/v1/catalog/facets", "/api/v1/works/{id}"):
        operation = paths[path]["get"]
        parameters = operation.get("parameters", [])
        if contextual in parameters:
            parameters.remove(contextual)
            if not parameters:
                del operation["parameters"]
    for name, fields in {
        "CatalogPlanet": ("artworkId", "description"),
        "FacetOption": ("description",),
        "Planet": ("artworkId",),
    }.items():
        schema = schemas[name]
        for field in fields:
            if field not in schema["required"]:
                schema["properties"].pop(field, None)
    watch_actions = {
        "name": "Prefer", "in": "header",
        "description": "Send include=watch-actions for optional watch action details.",
        "schema": {"type": "string"},
    }
    home_preferences = {
        **watch_actions,
        "description": "Send include=watch-actions for optional watch action details, and omit=featured to skip generating the featured shelf. Multiple preferences may be comma-separated.",
    }
    for path in ("/api/v1/catalog/home", "/api/v1/catalog/episodes"):
        operation = paths[path]["get"]
        parameters = operation.get("parameters", [])
        preference = home_preferences if path == "/api/v1/catalog/home" else watch_actions
        if preference in parameters:
            parameters.remove(preference)
            if not parameters:
                del operation["parameters"]
    # Rune can narrow the same release feed; Compose omits the optional library
    # scope and continues sending its original watch-state values.
    episode_params = paths["/api/v1/catalog/episodes"]["get"]["parameters"]
    scope = {
        "name": "library", "in": "query", "schema": {
            "type": "string", "default": "all",
            "enum": ["all", "modern-cartoon", "arabic-cartoon", "eastern-animation",
                     "western-animation", "live-movies", "western-series", "arabic-series"],
        },
    }
    if scope in episode_params:
        episode_params.remove(scope)
    for param in episode_params:
        if param["name"] == "watchState" and param["schema"].get("enum") == ["all", "watched", "unwatched", "following"]:
            param["schema"]["enum"].remove("following")
    viewing = schemas["HomeViewingItem"]
    for field in ("hasLinkedFile", "startsNewSeason", "runtimeMinutes", "installmentKind"):
        if field not in viewing["required"]:
            viewing["properties"].pop(field, None)
    work = schemas["WorkSummary"]
    if "releaseStatus" not in work["required"]:
        work["properties"].pop("releaseStatus", None)
    installment = schemas["UpcomingInstallment"]
    for optional_addition in ("banner", "summary"):
        if optional_addition not in installment["required"]:
            installment["properties"].pop(optional_addition, None)
    # Older clients omit the preference; the HTTP fixture checks the unextended response.
    server_info = paths["/api/v1/server/info"]["get"]
    preference = {
        "name": "Prefer",
        "in": "header",
        "description": "Send include=torrent-playback to request the optional torrent playback capability.",
        "schema": {"type": "string"},
    }
    server_capabilities = schemas["ServerInfo"]["properties"]["capabilities"]
    if preference in server_info.get("parameters", []) and "torrentPlayback" not in server_capabilities.get("required", []):
        server_info["parameters"].remove(preference)
        if not server_info["parameters"]:
            del server_info["parameters"]
        server_capabilities["properties"].pop("torrentPlayback", None)
    security = {
        "default": document.get("security"),
        "schemes": document["components"]["securitySchemes"],
    }
    return {"paths": paths, "schemas": schemas, "security": security}


def main():
    baseline = json.loads(subprocess.check_output(
        ["git", "show", f"{BASELINE}:{BASELINE_CONTRACT}"], cwd=ROOT, text=True,
    ))
    current = json.loads(CONTRACT.read_text())
    old_contract = viewer_contract(baseline)
    new_contract = viewer_contract(current)
    if old_contract != new_contract:
        old_lines = json.dumps(old_contract, indent=2, sort_keys=True).splitlines(keepends=True)
        new_lines = json.dumps(new_contract, indent=2, sort_keys=True).splitlines(keepends=True)
        print("".join(difflib.unified_diff(old_lines, new_lines, "0.2.0 viewer", "current viewer")))
        return 1
    print(f"Compose viewer contract matches 0.2.0 across {len(VIEWER_PATHS)} paths and {len(new_contract['schemas'])} schemas.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
