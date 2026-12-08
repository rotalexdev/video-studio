#!/usr/bin/env bash
# Proves scripts/next-version.sh against throwaway git repositories.
set -u

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NEXT="$ROOT/scripts/next-version.sh"
FAILURES=0

note() { printf '%s\n' "$*"; }

make_repo() {
    local dir
    dir="$(mktemp -d)"
    git -C "$dir" init -q -b main
    git -C "$dir" config user.email test@example.invalid
    git -C "$dir" config user.name Test
    printf '%s' "$dir"
}

commit() {
    local dir="$1" subject="$2" body="${3:-}"
    printf 'x\n' >> "$dir/data.txt"
    git -C "$dir" add data.txt >/dev/null
    if [ -n "$body" ]; then
        git -C "$dir" commit -q -m "$subject" -m "$body"
    else
        git -C "$dir" commit -q -m "$subject"
    fi
}

expect() {
    local desc="$1" dir="$2" expected="$3"
    local actual
    actual="$(cd "$dir" && bash "$NEXT" 2>/dev/null)" || actual="EXIT:$?"
    if [ "$actual" = "$expected" ]; then
        note "ok: $desc"
    else
        note "FAIL: $desc — expected [$expected] got [$actual]"
        FAILURES=$((FAILURES + 1))
    fi
    rm -rf "$dir"
}

expect_exit() {
    local desc="$1" dir="$2"
    if (cd "$dir" && bash "$NEXT") >/dev/null 2>&1; then
        note "FAIL: $desc — expected non-zero exit, got success"
        FAILURES=$((FAILURES + 1))
    else
        note "ok: $desc"
    fi
    rm -rf "$dir"
}

# feat on 0.x -> minor
D="$(make_repo)"; commit "$D" "chore: bootstrap"; git -C "$D" tag v0.1.0
commit "$D" "feat(studio): add thing"; expect "feat bumps minor on 0.x" "$D" "0.2.0 minor"

# fix on 0.x -> patch
D="$(make_repo)"; commit "$D" "chore: bootstrap"; git -C "$D" tag v0.1.0
commit "$D" "fix: repair thing"; expect "fix bumps patch" "$D" "0.1.1 patch"

# breaking bang on 0.x -> minor (pre-1.0 policy)
D="$(make_repo)"; commit "$D" "chore: bootstrap"; git -C "$D" tag v0.1.0
commit "$D" "feat(core)!: change contract"; expect "breaking on 0.x bumps minor" "$D" "0.2.0 minor"

# breaking footer on >=1 -> major
D="$(make_repo)"; commit "$D" "chore: bootstrap"; git -C "$D" tag v1.2.3
commit "$D" "fix: repair thing" "BREAKING CHANGE: config moved"
expect "breaking footer on 1.x bumps major" "$D" "2.0.0 major"

# feat+fix on >=1 -> minor wins
D="$(make_repo)"; commit "$D" "chore: bootstrap"; git -C "$D" tag v1.2.3
commit "$D" "fix: repair thing"; commit "$D" "feat: add thing"
expect "feat wins over fix on 1.x" "$D" "1.3.0 minor"

# docs only over a tag -> no releasable commits
D="$(make_repo)"; commit "$D" "chore: bootstrap"; git -C "$D" tag v0.1.0
commit "$D" "docs: tweak words"; expect_exit "docs-only range rejected" "$D"

# no tag at all, feat from root -> 0.1.0 (0.0.0 + minor)
D="$(make_repo)"; commit "$D" "feat: first feature"
expect "no-tag bootstrap feat" "$D" "0.1.0 minor"

if [ "$FAILURES" -ne 0 ]; then
    note "$FAILURES case(s) failed"
    exit 1
fi
note "all next-version cases passed"
