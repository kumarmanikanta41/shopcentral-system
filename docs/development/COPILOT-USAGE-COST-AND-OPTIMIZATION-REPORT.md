# Copilot Usage, Cost, and Cost-Optimization Report

**Prepared:** 2026-12-06  
**Scope:** ShopCentral project work visible in local Copilot session telemetry, current GitHub Copilot individual plan information, and open-source/free coding-assistant options.

## Executive summary

- The local session store contains **2 sessions** whose workspace path matches ShopCentral, dated **2026-12-05 through 2026-12-06**. The report's usage snapshot includes **1,084 model interactions**: 1,063 with `gpt-6-luna` and 21 with `mai-code-2-flash`.
- Recorded usage in those sessions was **103,629,335 input tokens** (including cached input) and **1,066,089 output tokens**. Cached reads and writes are subsets of the input count and must not be added to it again.
- Applying the current public per-token rates to the locally recorded model/token categories gives an estimated **US$1.93 token-rate equivalent** (about **193 GitHub AI Credits**, at $0.01 per credit). This is an estimate, **not an account invoice or verified Free-plan credit deduction**.
- You said you are on Copilot Free. Assuming no paid add-on or separate provider use, the **cash charge for this Free-plan work is $0**; it used the plan's included, limited access. The exact Free AI-credit allowance/drawdown is not visible in this local telemetry and should be checked in your GitHub account.
- For ongoing solo backend and React work, stay on **Free** while it meets your needs. If usage limits regularly interrupt work, **Copilot Pro** is the most reasonable first paid upgrade at current listed pricing; Pro+ and Max appear unnecessary unless your measured use or model needs justify them.
- To reduce future usage, scope requests tightly, keep conversations/task context lean, use a capable model only for complex decisions, and rely on focused repository instructions/skills plus deterministic tests. Consider **Continue + Ollama** for local model experiments with no per-token bill, while accounting for hardware, electricity, model licensing, and quality.

## 1. What the local records show

### Coverage and limitations

The local session database was queried for sessions created in the prior 365 days whose working directory contains `shopcentral-system`. It returned two matching sessions:

| Session date | Recorded model interactions | Models observed |
|---|---:|---|
| 2026-12-05–2026-12-06 (2 sessions) | **1,084 combined** | `gpt-6-luna`, `mai-code-2-flash` |

These are model interactions/calls recorded by the local telemetry, **not 1,084 user prompts**. A single agent task can make multiple model calls. The snapshot may not include the final report-writing turn or any usage not recorded on this machine.

This is not a query of your GitHub billing account. It may not include:

- Copilot activity from other workspaces, machines, accounts, or sessions that are not in this local store.
- Inline completion counts, which are tracked separately from AI-credit-billed chat/agent usage.
- Usage from another AI tool or a direct provider API key.
- Account-level included-credit balance, paid overage, discount, tax, or invoice details.

### Recorded token totals

| Measure | Recorded total | How to interpret it |
|---|---:|---|
| Input tokens | 103,629,335 | Includes cached input categories |
| Of which: uncached input | 193,648 | Derived by subtracting cache reads and writes |
| Of which: cache reads | 100,271,942 | Reused context; already included in input total |
| Of which: cache writes | 3,163,745 | Cached context creation; already included in input total |
| Output tokens | 1,066,089 | Generated output |
| Reasoning tokens | 557,071 | Separately reported; do not add without confirming whether it overlaps output |

**Do not sum input + cache read + cache write.** The cache columns describe categories within the input total. The direct input-plus-output count is approximately **104.70 million tokens** for these sessions; it is not the same as unique source-code tokens and not a billable-dollar figure by itself.

### Model-level breakdown and estimate

The following estimate uses the model IDs and token categories in local telemetry with the public Copilot model rates available on the report date. Prices are per million tokens.

| Model | Calls | Uncached input | Cached reads | Cache writes | Output | Approx. published-rate equivalent |
|---|---:|---:|---:|---:|---:|---:|
| GPT-6 Luna | 1,063 | 3,693 | 99,388,742 | 3,163,745 | 1,053,164 | **$1.9163** |
| MAI Code 2 Flash | 21 | 189,955 | 883,200 | 0 | 12,925 | **$0.0171** |
| **Total** | **1,084** | **193,648** | **100,271,942** | **3,163,745** | **1,066,089** | **about $1.93** |

Rate inputs used:

- GPT-6 Luna: $0.10/M uncached input, $0.01/M cached input, $0.125/M cache write, and $0.50/M output.
- MAI Code 2 Flash: $0.05/M uncached input, $0.005/M cached input, and $0.25/M output. The public pricing page identifies these as promotional rates through 2027-05-17.

GitHub states that **1 AI Credit = US$0.01**, so $1.93 is roughly 193 credits at those rates. This is a useful scale comparison, **not proof that precisely 193 Free credits were deducted**. Copilot account-level billing/credit records are authoritative. Model pricing, plan terms, promotions, and token accounting can change.

## 2. Copilot plan costs and reset

The figures below are the official individual-plan amounts shown on GitHub documentation/pricing when this report was prepared. Prices are in USD, before any applicable taxes, currency conversion, or future price changes.

| Plan | Listed monthly price | Included AI-credit value shown in current docs | Fit for this project |
|---|---:|---:|---|
| Free | $0 | Limited AI-credit allowance; the specific Free allowance is not stated in the public billing table | Best while its chat/agent limits are sufficient |
| Pro | $10 | $15 total monthly credits (1,500 credits: $10 base + $5 flex) | **Recommended first paid tier** for regular individual development |
| Pro+ | $39 | $70 total monthly credits (7,000 credits: $39 base + $31 flex) | Consider only if Pro usage/model access is routinely insufficient |
| Max | $100 | $200 total monthly credits (20,000 credits: $100 base + $100 flex) | Likely excessive for one developer unless sustained high-volume use is measured |

Other distinctions:

- Copilot Free currently lists **2,000 code completions per month**. Completions are a separate meter from chat/agent AI Credits; do not treat that number as a chat-token allowance.
- Free has limited chat/agent usage and auto model selection. The exact included Free AI-credit allowance is not listed in the public billing page I checked; view your account's usage/entitlements.
- Paid-plan code completions are listed as unlimited. Chat, Agent mode, CLI, and other model-driven features consume AI Credits based on model and token use.
- Included AI Credits reset on the **first day of each calendar month at 00:00 UTC** and do not carry over. That is **05:30 India Standard Time on January 1**.
- Older material may describe premium-request quotas. Current individual billing documentation is usage-based; legacy request billing applies only to certain existing annual paid subscribers. Use the billing page applicable to your account rather than old quota figures.
- Paid plans may allow additional metered usage. Before enabling it, inspect **Settings > Billing and licensing > Budgets and alerts** and configure the strictest spending limit available to your account. Do not assume usage automatically stops when included credits are exhausted.

### Plan recommendation for you

1. **Remain on Free through the next reset** and check the account usage screen after several representative development sessions. Free is the right cost while it supports your work.
2. If Free repeatedly blocks productive work, try **Pro for one monthly cycle**. At the current published rates, the project snapshot's roughly 193-credit model-value estimate is well below Pro's 1,500 monthly included credits, but future tasks may have different model/context costs.
3. Keep additional paid usage disabled or strictly capped unless you deliberately want to pay over the included amount.
4. Move to **Pro+** only if you consistently use most of Pro's allowance or specifically need its premium model availability. Do not start with Max for this solo project.
5. Recheck plan price and included credits before subscribing; GitHub can change the plan and credit structure.

## 3. Open-source and no-cost alternatives

“Open source,” “free to install,” and “free inference” are different things. An open-source IDE tool may still send requests to a paid model provider. A local model avoids per-token API charges but uses your machine's RAM/VRAM, CPU/GPU time, electricity, and disk. Model weights can have separate licenses and conditions.

| Option | What it provides | Cost profile | Recommendation/caveat |
|---|---|---|---|
| [Continue](https://github.com/continuedev/continue) + [Ollama](https://ollama.com/) | Open-source coding assistant/IDE workflow connected to locally served models | No model API bill when configured fully locally; hardware and electricity are not free | **Best first local experiment.** Check current JetBrains/IntelliJ plugin support before choosing it as your primary IDE integration. |
| [Ollama model library](https://ollama.com/library) | Local model runtime and model catalog; not a full coding assistant by itself | Local inference has no per-token charge; larger models need substantial RAM/VRAM and storage | Choose a model that fits your actual machine. For scale, the current [Qwen3-Coder listing](https://ollama.com/library/qwen3-coder) shows a 30B model download around 19 GB; memory overhead is additional. Verify the model's license before commercial use. |
| [Aider](https://github.com/Aider-AI/aider) | Open-source terminal pair-programming tool that edits a Git working tree | Tool is free/open source; a hosted model provider may charge. Local Ollama avoids provider token charges | Good for focused changes and reviewing diffs from IntelliJ's terminal. Review every diff and run tests yourself. |
| [Tabby](https://github.com/TabbyML/tabby) | Self-hosted coding assistant, especially useful for code completion | Self-hosting has hardware/operations cost; external model/provider choices may add cost | Consider if private, self-hosted completions become a priority; it is more infrastructure than needed to begin. |
| GitHub Copilot Free | Hosted Copilot in supported IDEs with limited chat/agent usage and monthly completions | $0 within the included allowance; subject to current limits | Easiest no-setup option. Continue using it while the limits are adequate. |

**Practical choice:** keep Copilot Free for convenient inline completions/chat, and try Continue + Ollama or Aider on a small, non-sensitive task. Compare Java/Spring correctness, React usefulness when that frontend exists, latency, context limits, and hardware use before changing your normal workflow. Do not send private source to a hosted alternative until you review its data and retention terms.

## 4. Roadmap to reduce Copilot token and credit use

### Before each task

1. Write one bounded task with the intended behavior, likely service/files, acceptance criteria, validation command, non-goals, and a stop condition.
2. Select the least expensive suitable model/effort. Use Auto/lightweight for routine documentation, small fixes, and straightforward tests; reserve stronger reasoning for architecture trade-offs, difficult debugging, or a scoped security review.
3. Start a fresh chat for an unrelated task. Long conversation history is repeatedly sent as context. Keep the existing thread only when its history is materially needed.
4. Open only relevant files and attach only the needed logs/snippets. Ask for bounded searches or summaries rather than full-file dumps and large test logs.
5. Keep the same model and reasoning/tool configuration during a session where practical; switching models or changing session configuration can reduce cache reuse.

### During implementation

1. For a complex feature, separate **research/plan** from **implementation**. Use deeper reasoning to create a concise plan, then implement the agreed plan in a focused session with a less expensive suitable model.
2. Do not plan every trivial change. For small, obvious edits, ask for the surgical change directly.
3. Use one agent for work that fits in one context. Delegate only substantial, independent work; each additional agent may add its own model usage and context.
4. Ask Copilot to change only the requested behavior and directly related tests/docs. Avoid repeated “also…” changes that enlarge every subsequent context.
5. Keep repository-wide custom instructions concise. Use path-specific instructions and on-demand skills for specialized workflows; long always-on instructions themselves consume context.
6. Use deterministic tools for correctness: focused tests, formatters, compiler errors, SQL explain plans, and linters. Give Copilot only the relevant failing output, not every log line.
7. Prefer a single coherent review/fix iteration over many open-ended requests. State when to stop and what evidence counts as done.

### After each task/session

1. Review the diff yourself; reject unrelated changes before asking Copilot for another pass.
2. Run the narrowest relevant tests first, then broader tests only when the change warrants them.
3. Record rough usage (plan allowance, selected model, task type, whether context was reused) for a week. Use the GitHub account's usage/credit view when available; local token telemetry is not a billing statement.
4. If you use Copilot CLI, use `/context` to inspect context and `/compact` to summarize a long session you need to continue; check that your installed CLI version supports these commands.
5. Before paying for extra usage, check the account budget and set a deliberate cap.

### Reusable prompt template

```text
Task:
Expected behavior / acceptance criteria:
Relevant files or service:
Non-goals:
Validation to run:
Stop when:
```

Providing this information upfront generally saves more than repeatedly correcting an ambiguous request.

## 5. How to verify your actual account usage

1. In GitHub, open **Settings > Billing and licensing** and inspect the Copilot plan and usage/entitlements section shown for your account.
2. Review **Budgets and alerts** for included-usage alerts and any additional-usage budget. Confirm whether the setting is a monitoring alert or a hard stop.
3. Check account invoices/payment history for actual charges. A model-token equivalent is not proof of a charge.
4. Compare the GitHub account view with the local session records only as a diagnostic; they cover different scopes and meters.

If GitHub's reported credit usage differs from the estimate above, trust GitHub's account-level billing data.

## 6. Sources checked

Official plan, billing, and optimization information:

- [GitHub Copilot plans and pricing](https://github.com/features/copilot/plans)
- [Usage-based billing for individuals](https://docs.github.com/en/copilot/concepts/billing-and-usage/individuals/billing)
- [Models and pricing for GitHub Copilot](https://docs.github.com/en/copilot/reference/copilot-billing/models-and-pricing)
- [Optimizing AI usage to reduce cost](https://docs.github.com/en/copilot/tutorials/optimize-ai-usage)
- [Setting up budgets for metered products](https://docs.github.com/en/billing/how-tos/set-up-budgets)

Open-source project references:

- [Continue repository and license](https://github.com/continuedev/continue)
- [Ollama model library](https://ollama.com/library)
- [Aider repository and license](https://github.com/Aider-AI/aider)
- [Tabby repository](https://github.com/TabbyML/tabby)

Prices and product terms were checked on 2026-12-06 and may change. The local telemetry snapshot was queried on the same date; it is not exported from GitHub Billing.
