#!/usr/bin/env python3
"""Verify owner-authorized same-branch release request; reserve version without signing secrets."""
import json
import os
import pathlib
import re
import subprocess
import sys
import urllib.request

REPO = "luxhypnomaster/DEVILEYES-optical-demo"
BRANCH = "review/mvp01-1-game-shell"
REF = "refs/heads/" + BRANCH
TAG_PREFIX = "devileyes-release-v"
ARTIFACT_PREFIX = "DEVILEYES-release-v"
WORKFLOW_ID = 444426395
PR_ID = 5704359893
REPO_ID = 1487325287
BASELINE = 11
SHA = re.compile(r"[0-9a-f]{40}\Z")
VERSION = re.compile(r"[1-9][0-9]{0,8}\Z")

def require(condition, message):
    if not condition:
        raise ValueError(message)

def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()

def read_request(path, raw):
    request = json.loads(raw)
    require(isinstance(request, dict) and set(request) == {"versionCode", "source_sha", "ci_run_id"},
            "Unexpected request fields")
    version, target, run = (request[k] for k in ("versionCode", "source_sha", "ci_run_id"))
    require(type(version) is int and VERSION.fullmatch(str(version)) and version > BASELINE,
            "Invalid versionCode")
    require(isinstance(target, str) and SHA.fullmatch(target), "Invalid source SHA")
    require(type(run) is int and run > 0, "Invalid CI run")
    require(path == f"release/requests/v{version}.json", "Request filename/version mismatch")
    return version, target, run

def check_ci(run, jobs, target, request_sha):
    require(run.get("head_sha") == target and run.get("head_branch") == BRANCH,
            "CI source mismatch")
    require(run.get("workflow_id") == WORKFLOW_ID and run.get("event") == "pull_request"
            and run.get("path") == ".github/workflows/android.yml", "Wrong CI workflow or event")
    require(run.get("repository", {}).get("full_name") == REPO
            and run.get("head_repository", {}).get("full_name") == REPO, "Foreign CI source")
    require(run.get("status") == "completed" and run.get("conclusion") == "success", "CI not successful")
    # The run's own head_sha above is the historical tested commit.
    # GitHub may hydrate the associated PR's nested head.sha from the
    # current branch after the request is appended. Accept only the
    # tested parent or the exact verified one-file request commit.
    require(any(p.get("number") == 3 and p.get("id") == PR_ID
                and p.get("head", {}).get("sha") in (target, request_sha)
                and p.get("head", {}).get("ref") == BRANCH
                and p.get("head", {}).get("repo", {}).get("id") == REPO_ID
                and p.get("base", {}).get("ref") == "main"
                and p.get("base", {}).get("repo", {}).get("id") == REPO_ID
                for p in run.get("pull_requests", [])),
            "CI not for this exact PR")
    for name in ("build", "verify-grimoire-ui"):
        matches = [j for j in jobs if j.get("name") == name]
        require(len(matches) == 1 and matches[0].get("status") == "completed"
                and matches[0].get("conclusion") == "success", "Required job not successful: " + name)

def check_version(version, tags, artifacts, requests=()):
    used = [BASELINE]
    for names, prefix, suffix in (
        (tags, "refs/tags/" + TAG_PREFIX, ""),
        (artifacts, ARTIFACT_PREFIX, ""),
        (requests, "release/requests/v", ".json"),
    ):
        for name in names:
            if not name.startswith(prefix):
                continue
            require(name.endswith(suffix), "Malformed version ledger entry")
            number = name[len(prefix):len(name)-len(suffix) if suffix else len(name)]
            require(VERSION.fullmatch(number), "Malformed version ledger entry")
            used.append(int(number))
    require(version > max(used), f"versionCode must exceed highest used/requested/reserved {max(used)}")

def api(path, payload=None):
    req = urllib.request.Request(
        "https://api.github.com/repos/" + REPO + "/" + path,
        data=None if payload is None else json.dumps(payload).encode(),
        headers={"Authorization": "Bearer " + os.environ["GH_TOKEN"],
                 "Accept": "application/vnd.github+json",
                 "X-GitHub-Api-Version": "2022-11-28",
                 "Content-Type": "application/json", "User-Agent": "DEVILEYES-release-request"})
    with urllib.request.urlopen(req, timeout=30) as response:
        return json.load(response)

def pages(path, key=None):
    seen = set()
    for page in range(1, 101):
        result = api(path + ("&" if "?" in path else "?") + f"per_page=100&page={page}")
        values = result if key is None else result[key]
        require(isinstance(values, list), "Invalid paged response")
        if not values:
            return
        fingerprint = json.dumps(values, sort_keys=True)
        require(fingerprint not in seen, "Repeated API page")
        seen.add(fingerprint)
        yield from values
        if len(values) < 100:
            return
    raise ValueError("Exceeded safe pagination bound")

def validate():
    event = json.loads(pathlib.Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    require(os.environ["GITHUB_EVENT_NAME"] == "push" and os.environ["GITHUB_REF"] == REF
            and os.environ["GITHUB_REPOSITORY"] == REPO, "Wrong repository/ref/event")
    require(os.environ["GITHUB_RUN_ATTEMPT"] == "1", "Rerun requires a fresh request and version")
    request_sha = os.environ["GITHUB_SHA"]
    require(SHA.fullmatch(request_sha) and event.get("after") == request_sha
            and event.get("ref") == REF and not event.get("forced") and not event.get("deleted"),
            "Invalid or forced push")
    require(git("rev-parse", "HEAD") == request_sha, "Checkout mismatch")
    parents = git("show", "-s", "--format=%P", request_sha).split()
    require(len(parents) == 1 and parents[0] == event.get("before"), "Request must be one direct commit")
    target = parents[0]
    changes = git("diff", "--name-status", "--no-renames", target, request_sha).splitlines()
    require(len(changes) == 1 and changes[0].startswith("A\t"), "Request must only add one new file")
    path = changes[0].split("\t", 1)[1]
    require(re.fullmatch(r"release/requests/v[1-9][0-9]{0,8}\.json", path), "Invalid request path")
    version, requested_target, run_id = read_request(path, git("show", request_sha + ":" + path))
    require(requested_target == target, "Requested SHA must be direct parent")
    branch = api("git/ref/heads/" + BRANCH)
    require(branch.get("object", {}).get("sha") == request_sha, "Branch advanced; stale request")
    pr = api("pulls/3")
    require(pr.get("id") == PR_ID and pr.get("number") == 3
            and pr.get("state") == "open" and pr.get("head", {}).get("sha") == request_sha
            and pr.get("head", {}).get("ref") == BRANCH
            and pr.get("head", {}).get("repo", {}).get("full_name") == REPO
            and pr.get("base", {}).get("ref") == "main"
            and pr.get("base", {}).get("repo", {}).get("full_name") == REPO, "PR identity mismatch")
    run = api(f"actions/runs/{run_id}")
    require(run.get("id") == run_id, "CI run ID mismatch")
    check_ci(run, list(pages(f"actions/runs/{run_id}/jobs?filter=latest", "jobs")), target, request_sha)
    tags = [r["ref"] for r in pages("git/matching-refs/tags/" + TAG_PREFIX)]
    artifacts = [a["name"] for a in pages("actions/artifacts", "artifacts")]
    requests = git("ls-tree", "-r", "--name-only", target, "--", "release/requests/").splitlines()
    check_version(version, tags, artifacts, requests)
    return version, target, run_id, request_sha

def main():
    require(len(sys.argv) == 2 and sys.argv[1] in ("validate", "reserve"), "Invalid operation")
    version, target, run_id, request_sha = validate()
    if sys.argv[1] == "reserve":
        reservation = api("git/refs", {"ref": f"refs/tags/{TAG_PREFIX}{version}", "sha": request_sha})
        require(reservation.get("ref") == f"refs/tags/{TAG_PREFIX}{version}"
                and reservation.get("object", {}).get("sha") == request_sha, "Reservation mismatch")
        print(f"Reserved versionCode {version}; never reuse even after failure")
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as out:
        out.write(f"version={version}\nsource_sha={target}\nci_run_id={run_id}\nrequest_sha={request_sha}\n")
    print(f"Verified source {target}, CI {run_id}, version {version}")

if __name__ == "__main__":
    main()
