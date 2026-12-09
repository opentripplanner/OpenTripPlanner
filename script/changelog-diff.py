#!/usr/bin/env python3

# Print the PRs merged between two git revisions, grouped by the PR type label (a label starting
# with '!'). The PRs are found in the git log, the labels are read from GitHub.

import json
import os
import re
import subprocess
import sys
import urllib.request

GITHUB_OWNER = 'opentripplanner'
GITHUB_REPO = 'OpenTripPlanner'
GITHUB_PR_URL = f'https://github.com/{GITHUB_OWNER}/{GITHUB_REPO}/pull/'
GITHUB_GRAPHQL_URL = 'https://api.github.com/graphql'
TOKEN_ENV_NAME = 'CUSTOM_RELEASE_GIT_HUB_API_TOKEN'
TYPE_LABEL_PREFIX = '!'
NO_TYPE_LABEL = 'No type label'
# Group headings that differ from the label name (without the '!' prefix)
GROUP_HEADINGS = {'Bug': 'Bugfixes'}
# Number of PRs to look up in one GraphQL request
GRAPHQL_BATCH_SIZE = 50

# Merge commit subject: "Merge pull request #8190 from ibi-group/pickup-dropoff-stop-call"
MERGE_PR_PATTERN = re.compile(r'^Merge pull request #(\d+) ')
# Squash-merged commit subject: "Add pick up and drop off types (#8190)"
SQUASH_PR_PATTERN = re.compile(r'^(.*) \(#(\d+)\)$')
# A PR merged directly into a release (custom-release.py): "Merge branch 'pull-request-8190'..."
RELEASE_PR_PATTERN = re.compile(r"^Merge branch 'pull-request-(\d+)'")
# Marker for PRs merged directly into the release
RELEASE_PR_MARKER = '🧪'


class PullRequest:
    def __init__(self, number, title):
        self.number = number
        self.title = title
        self.labels = []
        # The PR is merged directly into a release, it is not (yet) merged upstream
        self.in_release = False
        # False if GitHub has no such PR upstream, then it is a PR in a fork or config branch.
        self.exists_upstream = True

    # The label used to group the PR, the first '!' label, or None if the PR has no type label.
    def type_label(self):
        return next((it for it in self.labels if it.startswith(TYPE_LABEL_PREFIX)), None)

    def description(self):
        marker = f' {RELEASE_PR_MARKER}' if self.in_release else ''
        return f'{self.title} [#{self.number}]({GITHUB_PR_URL}{self.number}){marker}'


def print_help():
    print("Expected arguments: <git-ref-A> <git-ref-B> [title] [--exclude <git-ref>]...", file=sys.stderr)
    print("  - git-ref-A/B : Git tag, branch or commit hash to identify the commit to use.", file=sys.stderr)
    print("  - title : An optional title to use, default is 'Changelog'.", file=sys.stderr)
    print("  - --exclude : Skip the commits reachable from the given git ref, like a config branch", file=sys.stderr)
    print("                in the fork. May be repeated.", file=sys.stderr)
    print("", file=sys.stderr)
    print("The PRs are found in the git log. A..B are listed as 'Added PRs', B..A as 'Removed", file=sys.stderr)
    print("PRs'. The PRs are grouped by the PR label starting with '!'. The labels are read from", file=sys.stderr)
    print(f"GitHub using the {TOKEN_ENV_NAME} environment variable. If it is not set, the PRs", file=sys.stderr)
    print("are not grouped.", file=sys.stderr)


def main():
    args, excludes = parse_options(sys.argv[1:])
    if len(args) < 2 or len(args) > 3:
        print_help()
        exit(1)

    ref_a = args[0]
    ref_b = args[1]
    title = args[2] if len(args) > 2 else 'Changelog'

    added = read_pull_requests(f'{ref_a}..{ref_b}', excludes)
    removed = read_pull_requests(f'{ref_b}..{ref_a}', excludes)
    read_labels(added + removed)
    added = [pr for pr in added if pr.exists_upstream]
    removed = [pr for pr in removed if pr.exists_upstream]

    print_summary(title, ref_a, ref_b, added, removed)


# Split the arguments into the positional arguments and the '--exclude' git refs.
def parse_options(args):
    positional = []
    excludes = []
    i = 0
    while i < len(args):
        arg = args[i]
        if arg in ('-h', '--help'):
            print_help()
            exit(1)
        elif arg == '--exclude' and i + 1 < len(args):
            excludes.append(args[i + 1])
            i += 1
        elif arg.startswith('--exclude='):
            excludes.append(arg[len('--exclude='):])
        elif arg.startswith('-'):
            print(f'Unknown option: {arg}', file=sys.stderr)
            print_help()
            exit(1)
        else:
            positional.append(arg)
        i += 1
    return positional, excludes


# Find the PRs merged in the given git revision range, the oldest first. Upstream PRs are merged
# with a merge commit or squash-merged ('<title> (#8190)'). The commits reachable from the excluded
# refs are skipped. These are the config branches in the fork, they contain PRs with numbers that do
# not belong to the upstream repo.
def read_pull_requests(rev_range, excludes):
    cmd_args = ['git', 'log', '--reverse', '--format=%H%x1f%s%x1f%b%x1e', rev_range]
    cmd_args += [f'^{it}' for it in excludes]
    p = subprocess.run(args=cmd_args, capture_output=True, text=True, timeout=60)

    if p.returncode:
        print(p.stderr, file=sys.stderr)
        print(f'\nERROR! Execution failed: {cmd_args}', file=sys.stderr)
        exit(p.returncode)

    pull_requests = {}
    for entry in p.stdout.split('\x1e'):
        # Note! str.strip() also removes the \x1f separator when the body is empty.
        entry = entry.strip('\n')
        if not entry:
            continue
        commit_hash, subject, body = entry.split('\x1f', 2)
        in_release = False
        if m := RELEASE_PR_PATTERN.match(subject):
            in_release = True
            # The merge commit has no PR title. Use the merge commit subject until the real title
            # is read from GitHub.
            pr_title = subject
        elif m := MERGE_PR_PATTERN.match(subject):
            # The PR title is the first line in the body of the merge commit
            pr_title = next((it.strip() for it in body.splitlines() if it.strip()), subject)
        elif m := SQUASH_PR_PATTERN.match(subject):
            pr_title = m.group(1)
        else:
            continue
        number = int(m.group(m.lastindex))
        pr = pull_requests.setdefault(number, PullRequest(number, pr_title))
        pr.in_release = pr.in_release or in_release
    return list(pull_requests.values())


# Read the labels and the title for the given PRs from GitHub. The title in GitHub is preferred, it
# may have been edited after the PR was merged. PRs not found upstream, like PRs in a fork, are marked
# and skipped. Without a token the PRs are left without labels, and no PRs are skipped.
def read_labels(pull_requests):
    if not pull_requests:
        return
    token = os.environ.get(TOKEN_ENV_NAME)
    if not token:
        print(f'WARNING! {TOKEN_ENV_NAME} is not set, the PRs are not grouped by label.',
              file=sys.stderr)
        return
    for i in range(0, len(pull_requests), GRAPHQL_BATCH_SIZE):
        batch = pull_requests[i:i + GRAPHQL_BATCH_SIZE]
        data = query_github(token, batch)
        for pr in batch:
            node = data.get(f'pr{pr.number}')
            if node:
                pr.title = node['title']
                pr.labels = [label['name'] for label in node['labels']['nodes']]
            else:
                pr.exists_upstream = False


def query_github(token, pull_requests):
    fields = ' '.join(
        f'pr{pr.number}: pullRequest(number: {pr.number}) {{ title labels(first: 50) {{ nodes {{ name }} }} }}'
        for pr in pull_requests
    )
    query = f'query {{ repository(owner: "{GITHUB_OWNER}", name: "{GITHUB_REPO}") {{ {fields} }} }}'
    request = urllib.request.Request(
        GITHUB_GRAPHQL_URL,
        data=json.dumps({'query': query}).encode('utf-8'),
        headers={'Authorization': f'Bearer {token}', 'Content-Type': 'application/json'},
    )
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            doc = json.load(response)
    except OSError as e:
        print(f'\nERROR! GitHub GraphQL query failed: {e}', file=sys.stderr)
        exit(1)
    if not doc.get('data') or not doc['data'].get('repository'):
        print(f'\nERROR! GitHub GraphQL query failed: {doc.get("errors")}', file=sys.stderr)
        exit(1)
    return doc['data']['repository']


# Print the summary: the added and removed PRs, and the legend for the release PR marker.
def print_summary(title, ref_a, ref_b, added, removed):
    print(f'\n## {title} _{ref_a}_ vs _{ref_b}_\n')
    if not added and not removed:
        print('No changes!')
    if added:
        print_pull_requests('Added PRs', added)
    if removed:
        print_pull_requests('Removed PRs', removed)
    if any(pr.in_release for pr in added + removed):
        print(f'{RELEASE_PR_MARKER} = PR merged directly into the release, not merged upstream.')


# Print the PRs grouped by type label, the groups are sorted by name and the PRs without a type
# label are listed last.
def print_pull_requests(heading, pull_requests):
    print(f'### {heading}')
    groups = {}
    for pr in pull_requests:
        groups.setdefault(pr.type_label(), []).append(pr)

    # Without labels (no token) all PRs are in the same group, skip the group heading.
    if list(groups) == [None] and not any(pr.labels for pr in pull_requests):
        print_list(pull_requests)
    else:
        for label in sorted(it for it in groups if it is not None):
            name = label[len(TYPE_LABEL_PREFIX):].strip()
            print(f'\n#### {GROUP_HEADINGS.get(name, name)}')
            print_list(groups[label])
        if None in groups:
            print(f'\n#### {NO_TYPE_LABEL}')
            print_list(groups[None])
    print()


def print_list(pull_requests):
    for pr in pull_requests:
        print(f'- {pr.description()}')


if __name__ == '__main__':
    main()
