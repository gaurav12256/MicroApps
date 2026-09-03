# Installed Skills — Inventory & Install Reference

Skills are reusable instruction sets (`SKILL.md` + optional `references/`, `templates/`, `scripts/`) that an agent loads on demand when your request matches the skill's description. They follow the open [Agent Skills spec](https://agentskills.io), so the same folder works across Kiro CLI, Claude Code, Cursor, Codex, OpenCode, and ~70 other agents.

**Where Kiro looks:** `~/.kiro/skills/*/SKILL.md` (global, all projects) and `.kiro/skills/*/SKILL.md` (per project). The default agent loads these automatically — no config needed. Note the glob is only **one level deep**: a skill must be at `skills/<name>/SKILL.md`.

**Installed via:** the [`skills`](https://github.com/vercel-labs/skills) CLI (`npx skills`), which keeps a canonical copy in `~/.agents/skills/` and links it into each agent's directory. Install state lives in `~/.agents/.skill-lock.json`.

---

## Cloudflare platform — 14 skills

Source: **[github.com/cloudflare/skills](https://github.com/cloudflare/skills)** · all retrieval-first (they prefer live Cloudflare docs over the model's pre-trained knowledge, which goes stale fast on this platform).

| Skill | What it's for | Link |
|---|---|---|
| `cloudflare` | Umbrella skill for the whole platform: Workers, Pages, KV/D1/R2, Workers AI, Vectorize, Tunnel, Spectrum, WAF, DDoS, Terraform/Pulumi. Start here for any Cloudflare task | [↗](https://github.com/cloudflare/skills/tree/main/skills/cloudflare) |
| `workers-best-practices` | Writing and reviewing Worker code against production standards — streaming, floating promises, global state, secrets, bindings, observability, `wrangler.jsonc` | [↗](https://github.com/cloudflare/skills/tree/main/skills/workers-best-practices) |
| `wrangler` | Correct CLI syntax before you run it — deploys, KV, R2, D1, Vectorize, Hyperdrive, Queues, Workflows, Pipelines, Secrets Store | [↗](https://github.com/cloudflare/skills/tree/main/skills/wrangler) |
| `durable-objects` | Stateful coordination: chat rooms, multiplayer, booking systems. RPC methods, SQLite storage, alarms, WebSockets, Vitest testing | [↗](https://github.com/cloudflare/skills/tree/main/skills/durable-objects) |
| `agents-sdk` | Building stateful AI agents — Agent class, state, callable RPC, Workflows, durable execution, queues, MCP servers, streaming chat, voice, React hooks | [↗](https://github.com/cloudflare/skills/tree/main/skills/agents-sdk) |
| `sandbox-next` | Secure execution of untrusted code on `@cloudflare/sandbox@next` (SDK 1.0 preview) — code interpreters, AI runners, CI-like jobs, terminals, mounts, tunnels, preview URLs. Use for new projects | [↗](https://github.com/cloudflare/skills/tree/main/skills/sandbox-next) |
| `sandbox-stable` | Same ground on the current stable `@cloudflare/sandbox` — commands, sessions, files, ports, tunnels, bridge, deprecated-API cleanup | [↗](https://github.com/cloudflare/skills/tree/main/skills/sandbox-stable) |
| `sandbox-migrate-to-next` | Porting a stable Sandbox app up to 1.0 / `@next` | [↗](https://github.com/cloudflare/skills/tree/main/skills/sandbox-migrate-to-next) |
| `sandbox-sdk` | Superseded by the three above — see *Known gaps* | — |
| `cloudflare-email-service` | Sending and receiving transactional email (Workers binding or REST), Email Routing, SPF/DKIM/DMARC deliverability. Worth loading even for "just add email" | [↗](https://github.com/cloudflare/skills/tree/main/skills/cloudflare-email-service) |
| `turnstile-spin` | End-to-end CAPTCHA/bot protection: scans the codebase, creates the widget via API, deploys the siteverify Worker, writes frontend snippets, validates | [↗](https://github.com/cloudflare/skills/tree/main/skills/turnstile-spin) |
| `web-perf` | Performance auditing via Chrome DevTools MCP — Core Web Vitals (LCP, INP, CLS), render-blocking resources, dependency chains, caching, a11y gaps | [↗](https://github.com/cloudflare/skills/tree/main/skills/web-perf) |
| `cloudflare-one` | Zero Trust / SASE work: Access, Gateway, WARP, Tunnel, Cloudflare WAN, DLP, CASB, device posture, identity | [↗](https://github.com/cloudflare/skills/tree/main/skills/cloudflare-one) |
| `cloudflare-one-migrations` | Migrating off Zscaler ZIA/ZPA, Palo Alto, legacy VPN/SWG to Cloudflare One — assessments, policy mapping, rollout plans, parity/gap analysis | [↗](https://github.com/cloudflare/skills/tree/main/skills/cloudflare-one-migrations) |

Install all of them:

```bash
npx skills add cloudflare/skills --skill '*' -g -a kiro-cli
```

Install one:

```bash
npx skills add cloudflare/skills --skill wrangler -g -a kiro-cli
```

Alternative for Claude Code (plugin marketplace, also wires up Cloudflare's remote MCP servers for API, docs, bindings, builds, and observability):

```
/plugin marketplace add cloudflare/skills
/plugin install cloudflare@cloudflare
```

---

## Android & mobile — 3 skills

Each from a different community repo. Linked into `~/.kiro/skills/` as junctions pointing at `~/.agents/skills/`.

| Skill | What it's for | Source |
|---|---|---|
| `android-development` | Production Android apps following Google's official architecture guidance and NowInAndroid patterns — Kotlin, Compose, MVVM, Hilt, Room, multi-module setups. Triggers on creating projects, screens, ViewModels, repositories, feature modules | [dpconde/claude-android-skill](https://github.com/dpconde/claude-android-skill) |
| `android-kotlin-development` | Broader Kotlin/Android development guidance from a large prompt-and-skill collection | [aj-geddes/useful-ai-prompts](https://github.com/aj-geddes/useful-ai-prompts) |
| `mobile-android-design` | Material Design 3 (Material You) and Jetpack Compose UI — theming, dynamic color, adaptive layouts for phones/tablets/foldables, Navigation Compose, accessible interfaces | [wshobson/agents](https://github.com/wshobson/agents) (`plugins/ui-design`) |

```bash
npx skills add dpconde/claude-android-skill -g -a kiro-cli
npx skills add aj-geddes/useful-ai-prompts --skill android-kotlin-development -g -a kiro-cli
npx skills add wshobson/agents --skill mobile-android-design -g -a kiro-cli
```

---

## Design, UI & motion — 4 skills

| Skill | What it's for | Source |
|---|---|---|
| `web-design-craft` | Designing and building sites at an award-winning craft bar: six named aesthetic directions with token blocks, OKLCH color and fluid type systems, layout patterns (hero, bento, pricing, forms), a motion budget with duration/easing tables, and a pre-ship quality gate covering a11y, Core Web Vitals, and machine readability. Also the fix when a page "looks generic / AI-generated" | Authored locally — `~/.kiro/skills/web-design-craft/` |
| `frontend-design` | Aesthetic direction for new or reshaped UI — typography, visual intent, avoiding templated defaults | [anthropics/skills](https://github.com/anthropics/skills/tree/main/skills/frontend-design) |
| `web-design-guidelines` | Reviews UI code against the Web Interface Guidelines — accessibility, UX, design audits | [vercel-labs/agent-skills](https://github.com/vercel-labs/agent-skills/tree/main/skills/web-design-guidelines) |
| `review-animations` | Strict motion-craft reviewer derived from Emil Kowalski's design-engineering philosophy. Defaults to flagging; approval is earned | [emilkowalski/skills](https://github.com/emilkowalski/skills/tree/main/skills/review-animations) |

`web-design-craft` is not from a repo, so it won't appear in `npx skills list`. To use it elsewhere, copy the folder into that agent's skills directory (see *Portability* below) or push it to a repo and `npx skills add <your-repo>`. Contents: `SKILL.md` + `references/{visual-system,layout-patterns,motion,directions,quality-gate,inspiration}.md` + `templates/tokens.css`.

Its `references/motion.md` already distills the `review-animations` rules, so the two overlap by design — use `review-animations` when you want the reviewer stance rather than the build guidance.

```bash
npx skills add anthropics/skills --skill frontend-design -g -y -a kiro-cli
npx skills add vercel-labs/agent-skills --skill web-design-guidelines -g -y -a kiro-cli
npx skills add emilkowalski/skills --skill review-animations -g -y -a kiro-cli
```

---

## Documents & artifacts — 5 skills

Source: **[github.com/anthropics/skills](https://github.com/anthropics/skills)**. The four document skills own their file format end to end — reading, editing, and creating — and bundle scripts, so they beat ad-hoc library calls.

| Skill | What it's for |
|---|---|
| `pdf` | Extract text/tables, merge, split, rotate, watermark, fill forms, encrypt/decrypt, extract images, OCR scanned pages |
| `docx` | Word documents and `.dotx` templates — TOCs, headings, page numbers, letterheads, images, find-and-replace, tracked changes, comments |
| `xlsx` | Spreadsheets (`.xlsx`, `.xlsm`, `.csv`, `.tsv`) — formulas, formatting, charts, cleaning messy tabular data, format conversion |
| `pptx` | Decks and `.potx` templates — creating, parsing, editing, combining/splitting, layouts, speaker notes, comments |
| `web-artifacts-builder` | Multi-component HTML artifacts with React, Tailwind, and shadcn/ui — for artifacts needing state or routing, not single-file snippets |

```bash
npx skills add anthropics/skills --skill pdf docx xlsx pptx web-artifacts-builder -g -y -a kiro-cli
```

---

## Meta / skill tooling — 2 skills

| Skill | What it's for | Source |
|---|---|---|
| `find-skills` | Discovery helper — searches [skills.sh](https://skills.sh) when you ask "how do I do X" or "is there a skill for X" | [vercel-labs/skills](https://github.com/vercel-labs/skills) |
| `skill-creator` | Authoring, editing, and optimizing skills; running evals and benchmarking a skill's trigger accuracy | [anthropics/skills](https://github.com/anthropics/skills/tree/main/skills/skill-creator) |

```bash
npx skills add vercel-labs/skills --skill find-skills -g -y -a kiro-cli
npx skills add anthropics/skills --skill skill-creator -g -y -a kiro-cli
```

---

## Known gaps and gotchas

- **`sandbox-sdk` is a stale name, still present.** Upstream split it into `sandbox-next` (1.0 preview, recommended for new projects), `sandbox-stable`, and `sandbox-migrate-to-next` — all three are now installed. The old `sandbox-sdk` folder was left in place because its canonical copy is shared with other agents; delete `~/.kiro/skills/sandbox-sdk` (or `npx skills remove sandbox-sdk`) once you're sure nothing else reads it, otherwise the agent may load outdated Sandbox guidance.
- **The 11 original Cloudflare skills are pinned as `local`.** `npx skills list` shows their canonical copy under `~/.gemini/antigravity/skills/`, not `~/.agents/skills/`, so `npx skills update` won't refresh them. Re-add from the repo to get upstream fixes: `npx skills add cloudflare/skills --skill '*' -g -y -a kiro-cli`.
- **Custom agents need explicit wiring.** The built-in agents inherit skills automatically; a custom agent in `.kiro/agents/<name>.json` needs `"resources": ["skill://.kiro/skills/*/SKILL.md"]` (or `chat.disableInheritingDefaultResources` left at `false`).
- **Junction vs copy.** Repo-sourced skills are normally symlinked/junctioned to one canonical copy, so `npx skills update` updates every agent at once. On Windows, junction creation can require elevation — the CLI silently falls back to `copy`, which is what happened for the skills added here, so each needs a re-add to update.

---

## Everyday commands

```bash
npx skills list                  # what's installed (add -g for global only)
npx skills find <query>           # search the skills.sh directory
npx skills update                 # update everything
npx skills update wrangler        # update one
npx skills remove <name>          # uninstall
npx skills init my-skill          # scaffold a new SKILL.md
npx skills use owner/repo@skill   # try one without installing
```

In Kiro itself: `/prompts` lists skills as slash commands, `/context` shows what's actually loaded, and any skill can be invoked directly as `/<skill-name>`.

---

## Portability

The same skill folder works everywhere; only the directory differs.

| Agent | Global path |
|---|---|
| Kiro CLI | `~/.kiro/skills/` |
| Claude Code | `~/.claude/skills/` |
| Cursor | `~/.cursor/skills/` |
| Codex | `~/.codex/skills/` |
| OpenCode | `~/.config/opencode/skills/` |
| Gemini CLI | `~/.gemini/skills/` |
| GitHub Copilot | `~/.copilot/skills/` |
| Amp / Warp / Zed / Cline | `~/.agents/skills/` |

One caveat for Kiro: the `allowed-tools` frontmatter field and `context: fork` are not supported, so skills relying on those degrade to plain instructions.

---

## Worth adding

Everything previously listed here is now installed. Remaining leads:

- [anthropics/skills](https://github.com/anthropics/skills) — 20 skills total; still unused here: `mcp-builder`, `webapp-testing`, `theme-factory`, `canvas-design`, `algorithmic-art`, `brand-guidelines`, `doc-coauthoring`, `internal-comms`, `claude-api`
- [emilkowalski/skills](https://github.com/emilkowalski/skills) — `animate`, `improve-animations`, `find-animation-opportunities`, `apple-design`, `prototype`, `pick-ui-library`
- [vercel-labs/agent-skills](https://github.com/vercel-labs/agent-skills) — `react-best-practices`, `composition-patterns`, `react-view-transitions`, `react-native-skills`, `vercel-optimize`, `deploy-to-vercel`, `writing-guidelines`
- [skills.sh](https://skills.sh) — searchable directory of the wider ecosystem (or just ask, now that `find-skills` is live)
