# Protected release request (REVIEW)
An explicit owner-authorized release uses a single new JSON file
`release/requests/vNN.json` in the same-repository review branch of PR 3.
Source SHA must be the immediate parent, already verified by Android CI
(build and verify-grimoire-ui). The request may not change any other file.
Fields: versionCode (integer), source_sha (40 hex), ci_run_id (integer).
Wait for successful PR CI of the actual source before creating a request.
The workflow builds the exact source, revalidates the request and atomically
creates a permanent devileyes-release-vNN tag at the request commit. Never
delete or move request files or reservation tags, even for failed releases.
A requested version is consumed; a new request requires a new higher number
and a newly verified source. Reruns cannot sign again.
The protected signing environment and access/reviewer policy remain unchanged.
A separate read-only signing job does not checkout or execute repository code.
Legacy manual signing on this review branch fails closed to avoid bypassing
the reservation. Main is not modified. Keep the environment restricted to
the review branch; owners must not authorize old workflows or other branches.
Historical release v11 is the initial floor. Current artifacts, request files
and tags are checked as well as the existing protected previous-version variable.
The workflow cannot circumvent environment approval, GitHub Actions permissions,
tag rules, or owner review. If the reservation job cannot create a tag,
it must fail closed; an authorized owner may resolve permission policy without
granting signing secrets to untrusted jobs. Do not retry with a lower version.
Never distribute diagnostic or unsigned APKs. Verify the signed artifact,
identity, certificate, version and SHA256SUMS before handing off.
Device update and visual acceptance remain separate from signing.
