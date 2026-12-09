#!/usr/bin/env bash
# Moves each repo's .opencode/index out of the git checkout into ~/.local/share/open-codebase-index,
# writes a local (git-excluded) .opencode/codebase-index.json with the new "indexPath", and adds
# that file to the repo's .git/info/exclude. Linux / macOS (bash 3.2+). Windows: use the .ps1 sibling.
set -u

usage() {
    cat <<'EOF'
Usage: move-opencode-index.sh --git-root <dir> [--git-root <dir> ...] [--index-root <dir>] [--absolute-paths] [--apply]

  --git-root <dir>    Directory that contains your Servoy git checkouts as direct children (required, repeatable).
  --index-root <dir>  Where the indexes go (default: ~/.local/share/open-codebase-index).
  --absolute-paths    Write absolute paths into codebase-index.json instead of the ~/ form.
  --apply             Do it. Without it the script only prints what it would do (dry run).

Close OpenChamber/opencode completely before running with --apply.
EOF
}

GIT_ROOTS=()
INDEX_ROOT=""
ABSOLUTE=0
APPLY=0
while [ $# -gt 0 ]; do
    case "$1" in
        --git-root) [ $# -ge 2 ] || { echo "error: --git-root needs a value" >&2; exit 2; }; GIT_ROOTS+=("$2"); shift 2 ;;
        --index-root) [ $# -ge 2 ] || { echo "error: --index-root needs a value" >&2; exit 2; }; INDEX_ROOT="$2"; shift 2 ;;
        --absolute-paths) ABSOLUTE=1; shift ;;
        --apply) APPLY=1; shift ;;
        -h|--help) usage; exit 0 ;;
        *) echo "error: unknown argument: $1" >&2; usage >&2; exit 2 ;;
    esac
done
if [ ${#GIT_ROOTS[@]} -eq 0 ]; then
    echo "error: at least one --git-root is required" >&2
    usage >&2
    exit 2
fi

DEFAULT_INDEX_ROOT="$HOME/.local/share/open-codebase-index"
[ -n "$INDEX_ROOT" ] || INDEX_ROOT="$DEFAULT_INDEX_ROOT"
INDEX_ROOT="${INDEX_ROOT%/}"
CONFIG_ROOT_TILDE='~/.local/share/open-codebase-index'
USE_TILDE=0
if [ "$INDEX_ROOT" = "$DEFAULT_INDEX_ROOT" ] && [ "$ABSOLUTE" -eq 0 ]; then USE_TILDE=1; fi
EXCLUDE_LINE='**/.opencode/codebase-index.json'

TARGETS="aggridcomponents
servoy-client
Servoy-Copilot
servoy-extra-components
servoy-mobile
bootstrapcomponents
bootstrapextracomponents
rhino
server
servoy-extensions
servoy_test
servoy-eclipse
servoy-eclipse/com.servoy.eclipse.designer.rfb/node
servoy-eclipse/com.servoy.eclipse.designer.wpm/node
servoy-eclipse/com.servoy.eclipse.ngclient.ui/node"

EXCLUDE_DONE=""
BUSY_SKIPPED=0

warn() { echo "WARNING: $*" >&2; }

file_mtime() { stat -c %Y "$1" 2>/dev/null || stat -f %m "$1" 2>/dev/null; }

get_key() { # <root> <rel>
    local label rel
    label=$(printf '%s' "$1" | sed -e 's#^[A-Za-z]:##' -e 's#[\\/][\\/]*#-#g' -e 's#^-*##' -e 's#-*$##')
    rel=$(printf '%s' "$2" | sed -e 's#[\\/][\\/]*#-#g')
    printf '%s-%s' "$label" "$rel"
}

# prints the reason and returns 0 when the index is (or may be) in use
in_use() { # <index dir>
    local d="$1" lease f owner pid now mt
    now=$(date +%s)
    for lease in "$d"/background-worker.*.lease; do
        [ -d "$lease" ] || continue
        for f in "$lease"/*; do
            [ -f "$f" ] || continue
            mt=$(file_mtime "$f")
            if [ -n "$mt" ] && [ $((now - mt)) -lt 60 ]; then
                echo "lease heartbeat written in the last 60s ($(basename "$lease"))"
                return 0
            fi
        done
    done
    for owner in "$d"/background-worker.*.lease/owner.json "$d"/indexing.lock/owner.json; do
        [ -f "$owner" ] || continue
        pid=$(sed -n 's/.*"pid"[[:space:]]*:[[:space:]]*\([0-9][0-9]*\).*/\1/p' "$owner" | head -n 1)
        if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then
            echo "process $pid from $(basename "$(dirname "$owner")")/owner.json is still running"
            return 0
        fi
    done
    return 1
}

move_index() { # <old> <new>
    local old="$1" new="$2" entries e rc=0
    mkdir -p "$new" || return 1
    entries=$(find "$old" -mindepth 1 -maxdepth 1 ! -name 'background-worker.*.lease' ! -name 'mcp-runtime' ! -name 'indexing.lock' -print)
    while IFS= read -r e; do
        [ -n "$e" ] || continue
        mv "$e" "$new"/ || rc=1
    done <<EOF
$entries
EOF
    [ $rc -eq 0 ] || return 1
    # only runtime state is left behind (recreated by the plugin)
    rm -rf "$old"/background-worker.*.lease "$old/mcp-runtime" "$old/indexing.lock"
    rmdir "$old" 2>/dev/null || warn "  old index dir still has files, left in place: $old"
    return 0
}

write_config() { # <cfg> <value>
    local cfg="$1" value="$2" tmp esc
    if [ -s "$cfg" ]; then
        if command -v jq >/dev/null 2>&1; then
            tmp=$(mktemp) && jq --arg p "$value" '.indexPath=$p' "$cfg" >"$tmp" && mv "$tmp" "$cfg" && return 0
        elif command -v node >/dev/null 2>&1; then
            node -e 'const fs=require("fs");const f=process.argv[1];const o=JSON.parse(fs.readFileSync(f,"utf8"));o.indexPath=process.argv[2];fs.writeFileSync(f,JSON.stringify(o,null,2)+"\n")' "$cfg" "$value" && return 0
        elif command -v python3 >/dev/null 2>&1; then
            python3 -c 'import json,sys;f=sys.argv[1];o=json.load(open(f));o["indexPath"]=sys.argv[2];open(f,"w").write(json.dumps(o,indent=2)+"\n")' "$cfg" "$value" && return 0
        fi
        warn "  could not merge into the existing $cfg (no jq/node/python3, or it is not valid JSON); add \"indexPath\": \"$value\" yourself"
        return 1
    fi
    esc=$(printf '%s' "$value" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g')
    printf '{\n  "indexPath": "%s"\n}\n' "$esc" >"$cfg"
}

exclude_file() { # <project dir> -> absolute path of the repo's info/exclude
    local proj="$1" p
    p=$(cd "$proj" 2>/dev/null && git rev-parse --git-path info/exclude 2>/dev/null) || return 1
    [ -n "$p" ] || return 1
    case "$p" in
        /*|[A-Za-z]:*) printf '%s' "$p" ;;
        *) printf '%s/%s' "$proj" "$p" ;;
    esac
}

for root in "${GIT_ROOTS[@]}"; do
    if [ ! -d "$root" ]; then echo "error: git root not found: $root" >&2; exit 2; fi
done

[ "$APPLY" -eq 1 ] || echo "DRY RUN (nothing is changed). Add --apply to execute."

for root in "${GIT_ROOTS[@]}"; do
    root="${root%/}"
    while IFS= read -r rel; do
        [ -n "$rel" ] || continue
        proj="$root/$rel"
        [ -d "$proj" ] || continue
        oc="$proj/.opencode"
        key=$(get_key "$root" "$rel")
        new="$INDEX_ROOT/$key"
        old="$oc/index"
        cfg="$oc/codebase-index.json"
        echo "== $proj"

        if [ -d "$old" ]; then
            if reason=$(in_use "$old"); then
                warn "  skipped: $reason. Close OpenChamber/opencode and rerun."
                BUSY_SKIPPED=$((BUSY_SKIPPED + 1))
                continue
            fi
            if [ -d "$new" ] && [ -n "$(ls -A "$new" 2>/dev/null)" ]; then
                warn "  skipped: target already has content: $new"
                continue
            fi
            if [ "$APPLY" -eq 1 ]; then
                if move_index "$old" "$new"; then
                    echo "  moved index -> $new"
                else
                    warn "  moving the index failed, config not written"
                    continue
                fi
            else
                echo "  [dry] move $old -> $new"
            fi
        else
            echo "  no existing index to move"
        fi

        if [ "$USE_TILDE" -eq 1 ]; then value="$CONFIG_ROOT_TILDE/$key"; else value="$new"; fi
        if [ "$APPLY" -eq 1 ]; then
            mkdir -p "$oc"
            if write_config "$cfg" "$value"; then echo "  wrote $cfg (indexPath = $value)"; fi
        else
            echo "  [dry] write $cfg (indexPath = $value)"
        fi

        if ex=$(exclude_file "$proj"); then
            exdir=$(cd "$(dirname "$ex")" 2>/dev/null && pwd -P) || exdir=$(dirname "$ex")
            exkey="$exdir/$(basename "$ex")"
            if ! printf '%s\n' "$EXCLUDE_DONE" | grep -qxF "$exkey"; then
                EXCLUDE_DONE="$EXCLUDE_DONE
$exkey"
                if ! { [ -f "$ex" ] && grep -qF '.opencode/codebase-index.json' "$ex"; }; then
                    if [ "$APPLY" -eq 1 ]; then
                        mkdir -p "$(dirname "$ex")"
                        printf '\n%s\n' "$EXCLUDE_LINE" >>"$ex" && echo "  added to $ex"
                    else
                        echo "  [dry] add '$EXCLUDE_LINE' to $ex"
                    fi
                fi
            fi
        else
            warn "  not a git checkout, exclude entry not added"
        fi
    done <<EOF
$TARGETS
EOF
done

if [ "$BUSY_SKIPPED" -gt 0 ]; then
    warn "$BUSY_SKIPPED index dir(s) were skipped because they are in use. Close OpenChamber/opencode completely and rerun."
fi
