# Omnia CLI

Build with `cargo build --release` in this directory. Run `omnia login https://server.example` and enter a machine token when prompted, or provide the token on standard input. Login validates the token before writing `~/.omnia/credentials.json`.

Run `omnia sync` to install accessible skills. Codex, Claude Code and Hermes are detected from their configuration directories; `CODEX_HOME`, `CLAUDE_CONFIG_DIR` and `HERMES_HOME` override the respective detection directories. Codex skills always go to `~/.agents/skills`; Claude Code and Hermes skills go into `skills` under their configuration directories. Common skills are copied to each detected tool, and tool-specific skills take precedence.

To disable detected tools, create `~/.omnia/config.json`, for example:

```json
{"disabled": ["CLAUDE_CODE", "HERMES"]}
```

The CLI tracks installed files in `~/.omnia/state.json`. It registers an unmanaged directory when its files match the server exactly; other unmanaged directories and locally changed installations are reported as conflicts. `omnia sync --force` permits replacing local changes in managed installations; unmanaged directories are never replaced. Removed server assets have only unmodified managed files removed. Skills containing files other than Markdown or plain text, or files starting with a shebang, require interactive approval when those files change; without a terminal they remain pending. Other asset types are skipped.

Run `omnia import <skill-folder>... [--target common|claude-code|codex|hermes]` to upload local skills and allow them on this machine. You can also pass a parent directory containing skill folders. The default target is `common`. Import requires an interactive terminal and an administrator password; it previews the files and whether each skill is new, identical, or a new version before confirmation. A new version also affects other machines already allowed that asset. Unsafe or unsupported files cause the entire skill to be skipped.

After import, sync can register an identical existing local folder as managed without rewriting it. If access is later revoked, sync removes its unchanged managed files, which can delete that folder.

Import follows symbolic links to skill folders and parent folders, and shows the real path in the preview. When the skill folder itself is a symbolic link, sync does not manage it and reports a conflict at that location. If only a parent folder is linked, sync can manage the skill folder and may delete it when access is revoked. Links inside a skill cause it to be skipped.

## Install, update, and remove

On macOS ARM and Linux x86_64 or ARM64, run `sh cli/install.sh`. On Windows x86_64, run `powershell -ExecutionPolicy Bypass -File cli/install.ps1`. Download these scripts from the repository first. Both scripts install the latest stable GitHub release and verify SHA256SUMS before replacing an existing binary. Run the same command again to update.

Set `OMNIA_VERSION` to a release tag to select a specific release, including a pre-release. Set `OMNIA_INSTALL_DIR` to change the installation directory. Defaults are `~/.local/bin` and `%LOCALAPPDATA%\Omnia\bin`. Add the directory to PATH yourself if needed. Remove the `omnia` or `omnia.exe` file from that directory to uninstall; credentials and synced skills are separate.
