#!/bin/bash
# Publish a directory of text/images as an orphan branch, since this is how the results are read back.
set -e
BR=$1; DIR=$2; W=$(mktemp -d)
cp -r "$DIR"/. "$W"; cd "$W"; git init -q; git config user.name ci; git config user.email ci@localhost
git add -A -f; git commit -qm "$GITHUB_WORKFLOW $GITHUB_RUN_ID $GITHUB_SHA"
git push -qf "https://x-access-token:$GH_TOKEN@github.com/$GITHUB_REPOSITORY" HEAD:refs/heads/$BR
