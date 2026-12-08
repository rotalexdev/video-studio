#!/usr/bin/env bash
# Computes the next SemVer from Conventional Commits since the last
# release tag, without any third-party action.
#
# Usage: scripts/next-version.sh [base-tag] [head-ref]
#   base-tag  newest merged v*.*.* tag when omitted; omit to start
#             from 0.0.0 over the whole history.
#   head-ref  HEAD when omitted.
# Prints exactly "<version> <major|minor|patch>". Exits 3 when the
# range holds no releasable commits (docs/chore/test only).
#
# Policy: feat -> minor, fix/perf -> patch, breaking (!: or a
# BREAKING CHANGE:/BREAKING-CHANGE: footer) -> major. While the
# current major is 0, breaking also bumps minor (pre-1.0 rule).
set -euo pipefail

head_ref="${2:-HEAD}"
base_ref="${1:-}"

if [ -z "$base_ref" ]; then
    base_ref="$(git tag --merged "$head_ref" --list 'v[0-9]*.[0-9]*.[0-9]*' --sort=-v:refname | head -n 1 || true)"
fi

last="0.0.0"
range="$head_ref"
if [ -n "$base_ref" ]; then
    stripped="${base_ref#v}"
    if [[ "$stripped" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
        last="$stripped"
        range="$base_ref..$head_ref"
    else
        echo "base is not a v<major>.<minor>.<patch> tag: $base_ref" >&2
        exit 2
    fi
fi

IFS='.' read -r major minor patch <<< "$last"

rank=0
for sha in $(git rev-list --reverse "$range"); do
    subject="$(git log -1 --format=%s "$sha")"
    body="$(git log -1 --format=%b "$sha")"
    case "$subject" in
        "Merge "*) continue ;;
    esac
    type=""
    bang=0
    subject_re='^([a-z]+)(\([^)]*\))?(!)?:[[:space:]]'
    if [[ $subject =~ $subject_re ]]; then
        type="${BASH_REMATCH[1]}"
        if [ -n "${BASH_REMATCH[3]:-}" ]; then
            bang=1
        fi
    else
        continue
    fi
    breaking="$bang"
    case "$body" in
        *"BREAKING CHANGE:"*|*"BREAKING-CHANGE:"*) breaking=1 ;;
    esac
    r=0
    if [ "$breaking" = 1 ]; then
        r=3
    elif [ "$type" = "feat" ]; then
        r=2
    elif [ "$type" = "fix" ] || [ "$type" = "perf" ]; then
        r=1
    fi
    if [ "$r" -gt "$rank" ]; then
        rank="$r"
    fi
done

if [ "$rank" = 0 ]; then
    echo "no releasable commits in range" >&2
    exit 3
fi

kind=""
if [ "$major" = "0" ]; then
    if [ "$rank" -ge 2 ]; then
        minor=$((minor + 1))
        patch=0
        kind="minor"
    else
        patch=$((patch + 1))
        kind="patch"
    fi
else
    if [ "$rank" = 3 ]; then
        major=$((major + 1))
        minor=0
        patch=0
        kind="major"
    elif [ "$rank" = 2 ]; then
        minor=$((minor + 1))
        patch=0
        kind="minor"
    else
        patch=$((patch + 1))
        kind="patch"
    fi
fi

printf '%s.%s.%s %s\n' "$major" "$minor" "$patch" "$kind"
