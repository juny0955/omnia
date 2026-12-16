# Omnia CLI

Build with `cargo build --release` in this directory. Run `omnia login https://server.example` and enter a machine token when prompted, or provide the token on standard input. Login validates the token before writing `~/.omnia/credentials.json`.

Run `omnia sync` to install accessible skills. Codex, Claude Code and Hermes are detected from their configuration directories; `CODEX_HOME`, `CLAUDE_CONFIG_DIR` and `HERMES_HOME` override the respective detection directories. Codex skills always go to `~/.agents/skills`; Claude Code and Hermes skills go into `skills` under their configuration directories. Common skills are copied to each detected tool, and tool-specific skills take precedence.

To disable detected tools, create `~/.omnia/config.json`, for example:

```json
{"disabled": ["CLAUDE_CODE", "HERMES"]}
```

The CLI tracks installed files in `~/.omnia/state.json`. It reports unmanaged directories and locally changed installations as conflicts. `omnia sync --force` permits replacing local changes in managed installations; unmanaged directories are never replaced. Removed server assets have only unmodified managed files removed. Skills containing files other than Markdown or plain text, or files starting with a shebang, require interactive approval when those files change; without a terminal they remain pending. Other asset types are skipped.
