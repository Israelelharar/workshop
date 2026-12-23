# workshop — הסדנה

One public repository for projects that do not have a repository of their own yet. Read this first, then the `CLAUDE.md` of the project you work on.

## Rules
- **Everything here is public, forever, history included.** No passwords, tokens, keys, `.env` files, phone numbers, addresses, client names or client material, recordings, private quotes, or server addresses. If a project needs any of these in its files, it does not belong here.
- Never add material that belongs to someone else: songs, photos from ads, paid templates.
- Talk to the user only in simple everyday Hebrew.
- **When a project becomes important** (real users, money, clients, private data, or many files), ask the user whether to give it a repository of its own. Do not move it without a yes.
- One folder for each project: `apps/<name>`, `web/<name>`, `bots/<name>`, `video/<name>`. Names in English, kebab-case. Each has a `CLAUDE.md` with what it is, how to run it, and a decisions log. Add a row to `README.md`.
- Heavy work (builds, long tests) runs in GitHub Actions and not on the user's PC, which is slow and busy.
- Add only the files of your own project to a commit. Several sessions may work here at once.

## Workflows
- `.github/workflows/<project>-<what>.yml`, with `working-directory` set to the project's folder.
- Start by hand (`workflow_dispatch`) or on push to the project's folder only. Never `pull_request_target`.
- `permissions: contents: read` unless more is needed. Outside actions are pinned to a full commit SHA. No secrets in logs: they are public too.
- Results are public as well. An Android app gets a test signature here and is signed on the PC.
