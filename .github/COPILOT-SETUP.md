# Copilot and Agent Customizations

This repository contains shared AI guidance for Copilot in VS Code and compatible agents. These files guide behavior; they do not replace code review, tests, workspace trust, or security controls.

## Included customizations

| File/folder | Purpose | How it is used |
|---|---|---|
| `copilot-instructions.md` | Repository-wide ShopCentral architecture, safety, and validation context | Automatically included in supported Copilot repository sessions |
| `instructions/*.instructions.md` | Backend, planned React frontend, and documentation rules | Applied to matching paths through `applyTo` |
| `../AGENTS.md` | Small cross-agent project entry point | Read by AGENTS.md-compatible agents |
| `agents/*.agent.md` | Backend engineer, frontend engineer, solution architect, and read-only security reviewer roles | Select from the VS Code Copilot agent picker |
| `skills/*/SKILL.md` | Reusable backend, React, security-review, and architecture-decision workflows | Available as skills/slash commands and may be selected by relevance |

Skills use the open Agent Skills format. Agent profiles use VS Code's Copilot custom-agent format and explicitly target the Copilot harness. The security reviewer has only read/search tools configured; still inspect its tool activity and findings.

## Enable and verify in VS Code

1. Open the `github-repo` folder itself as the workspace root.
2. In Copilot Chat, select the **Copilot** harness.
3. Run **Chat: Open Customizations** and confirm the repository instructions, four agents, and four skills are listed without format errors.
4. Try a small representative request in a new chat:
   - Backend: ask the backend engineer to explain a focused existing service test before making a change.
   - Frontend: ask the frontend engineer to inspect whether a React app and package manifest exist; do not ask it to scaffold for this discovery check.
   - Security: ask the security reviewer for a read-only review of one small, named code path.
   - Architecture: ask the architect to compare two approaches without editing files.
5. Review the referenced files, tool activity, output quality, and any workspace changes. Discovery in the picker does not guarantee that guidance was followed.

If you open a subfolder instead of the repository root, VS Code may need parent-repository customization discovery enabled (`chat.useCustomizationsInParentRepositories`). Opening this repository root is the simplest setup.

## Why there are no prompt files

Current VS Code guidance says `.prompt.md` files run only with the deprecated **Local** harness, which is scheduled for removal in February 2027. For reusable workflows in the **Copilot** harness, this repository uses Agent Skills instead. If prompt-file support or harness lifecycle changes, revisit this choice rather than adding a second competing workflow format.

## Maintenance

- Keep repository-wide instructions short; place language/folder-specific conventions in `.github/instructions/`.
- Add an agent only for a recurring role with a distinct job and output. Do not create an agent for every task.
- Keep skills focused and reusable; verify their names match their parent directory and their `SKILL.md` frontmatter.
- Re-test customizations after changing paths, build commands, service boundaries, or the supported Copilot harness.
- Never add credentials, local machine secrets, MCP server credentials, or unreviewed scripts to customization files.
