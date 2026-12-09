#!/usr/bin/env python3
"""
Assign reviewers to a pull request based on which code paths its changes touch.

The rules are read from .github/reviewer-assignment.json, see the '_comment' there. Reviewers are
added as assignees (not as GitHub requested reviewers). Nothing is done if the PR already has
assignees.

Usage:
  GH_REPO=owner/repo PR=123 assign_reviewers.py            # assign
  assign_reviewers.py --repo owner/repo --pr 123 --dry-run  # only print the decision
"""

import argparse
import fnmatch
import json
import os
import subprocess
import sys
from pathlib import Path

DEFAULT_CONFIG = Path(__file__).resolve().parent.parent / "reviewer-assignment.json"


def rule_shares(files, rules, default_threshold):
    """
    Return the matching rules as (share, rule) tuples sorted by share descending. A rule matches if
    the files matching its globs make up at least its threshold of the changed lines.
    """
    total = sum(f["additions"] + f["deletions"] for f in files)
    if total == 0:
        return []
    result = []
    for rule in rules:
        lines = sum(
            f["additions"] + f["deletions"]
            for f in files
            if any(fnmatch.fnmatchcase(f["filename"], p) for p in rule["paths"])
        )
        share = lines / total
        if lines > 0 and share >= rule.get("threshold", default_threshold):
            result.append((share, rule))
    result.sort(key=lambda r: -r[0])
    return result


def select_reviewers(matching_rules, author, organizations, max_assignees):
    """
    Pick reviewers from the matching rules, in order. Skip the author and anyone from an
    organization that is already represented among the selected reviewers.
    """
    selected = []
    used_orgs = set()
    for _, rule in matching_rules:
        for login in rule["reviewers"]:
            if len(selected) >= max_assignees:
                return selected
            org = organizations.get(login, login)
            if login == author or login in selected or org in used_orgs:
                continue
            selected.append(login)
            used_orgs.add(org)
    return selected


def gh_api(*args):
    return subprocess.run(
        ["gh", "api", *args], check=True, capture_output=True, text=True
    ).stdout


def fetch_pr(repo, pr):
    data = json.loads(gh_api(f"repos/{repo}/pulls/{pr}"))
    files = [
        json.loads(line)
        for line in gh_api(
            "--paginate",
            f"repos/{repo}/pulls/{pr}/files",
            "--jq",
            ".[] | {filename, additions, deletions}",
        ).splitlines()
        if line
    ]
    return data["user"]["login"], [a["login"] for a in data["assignees"]], files


def write_summary(lines):
    print("\n".join(lines))
    summary_file = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_file:
        with open(summary_file, "a") as f:
            f.write("\n".join(lines) + "\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__.strip().split("\n")[0])
    parser.add_argument("--repo", default=os.environ.get("GH_REPO"))
    parser.add_argument("--pr", default=os.environ.get("PR"))
    parser.add_argument("--config", default=DEFAULT_CONFIG)
    parser.add_argument("--dry-run", action="store_true", help="do not assign anyone")
    args = parser.parse_args()
    if not args.repo or not args.pr:
        parser.error("--repo/GH_REPO and --pr/PR are required")

    config = json.loads(Path(args.config).read_text())
    author, assignees, files = fetch_pr(args.repo, args.pr)

    if assignees:
        write_summary([f"PR already has assignees ({', '.join(assignees)}), nothing to do."])
        return

    matching = rule_shares(files, config["rules"], config["defaultThreshold"])
    selected = select_reviewers(
        matching, author, config["organizations"], config["maxAssignees"]
    )

    lines = ["### Reviewer assignment", ""]
    if matching:
        lines += ["| Rule | Share of changed lines |", "|---|---|"]
        lines += [f"| {rule['name']} | {share:.0%} |" for share, rule in matching]
    else:
        lines.append("No rule matched.")
    lines += ["", f"Selected: {', '.join(selected) if selected else 'nobody'}"]
    write_summary(lines)

    if not selected or args.dry_run:
        return

    response = json.loads(
        gh_api(
            "-X",
            "POST",
            f"repos/{args.repo}/issues/{args.pr}/assignees",
            *[arg for login in selected for arg in ("-f", f"assignees[]={login}")],
        )
    )
    # GitHub silently ignores users who can't be assigned, e.g. without access to the repository.
    assigned = {a["login"] for a in response["assignees"]}
    for login in selected:
        if login not in assigned:
            print(f"::warning::Could not assign {login}")


if __name__ == "__main__":
    sys.exit(main())
