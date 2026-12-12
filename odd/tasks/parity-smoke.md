# Parity: smoke scripts (T16–T19, T21–T25, T26–T45) — coverage mapping

Objective: close the three legacy smoke rows of PLAN §16.2 ("Port to JUnit") by mapping every smoke family to the Kotlin test suite built during its tool port, and adding the only assertions not already covered (inventory size ≥ 35, broll/calendar determinism).
Branch: `feat/parity-smoke`.
Test runner: Gradle + CI only.

## Mapping (smoke family → Kotlin tests)

### smoke_t16_t19
| Smoke checks | Kotlin coverage |
|---|---|
| T19 broll coverage/suggestions/determinism | `BrollAdvisorTest` (coverage math, layered suggestions, durations, determinism added here) |
| T17 identidad C1–C5 + hojas | `IdentityCheckerTest` (finding order C5/C4/C1/C2/C3, sheet rendering, poster resolution) |
| T18 voz_huella V3/V4 + gate | `VoiceprintCheckerTest` (V1–V4, consistent matrix) |
| T16 series G1/G2/G3 + `--nuevo` match | `SeriesPlannerTest` (states, G1/G2/G3/G5, overlap, new-topic matching) |

### smoke_t21_t25
| Smoke checks | Kotlin coverage |
|---|---|
| T21 boveda pieces/reuse/B2/B3/determinism | `VaultBuilderTest` + `DifflibRatioTest` |
| T22 tablero blocks/gate/determinism | `BoardBuilderTest` (golden board shape) |
| T23 calendario fill/stagger/invalid date/determinism | `CalendarPlannerTest` (+ determinism added here); invalid `--desde` is CLI parse level |
| T24 playbook P1/P2 gate | `PlaybookGeneratorTest` (gate findings over written sheets) |
| T25 link_bio pages/B1/B2 | `BioPageGeneratorTest` |

### smoke_t26_t45
| Family | Kotlin coverage |
|---|---|
| A qa_audio A1–A5 + exceptions | `AudioQaTest` (truncated/clipped/abrupt/integrity, exception downgrade) |
| B ab_hooks variants + write | `AbHookPlannerTest` |
| C retencion R1–R3 + suggestions | `RetentionAnalyzerTest` |
| D enrutador jaccard | `IdeaRouterTest` (+ `SeriesPlannerTest` overlap) |
| E doctor gate | `ReferenceDoctorTest` (doctor D1–D8) |
| F covers report | `ComposePostersServiceTest` (render path; count is fixture-data dependent) |
| G snapshot determinism/restore | `SnapshotManagerTest` (byte-equal recreation, restore round-trip) |
| H pacing P1/P2/score-100 | `PacingAnalyzerTest` |
| I optimizador O5 / dub pt-BR | `PublicationOptimizerTest` + `DubPlannerTest` |
| J mediakit determinism | `MediaKitGeneratorTest` (byte-equal renders) |
| K manual_op inventory/gates | `ManualInventoryTest` (+ size ≥ 35 added here) |
| L uso totals | `UsageTrackerTest` (totals math; live counts are fixture-data dependent) |
| M adaptador feasibility/draft | `AccountAdapterTest` |
| N campanas/fatiga gates | `CampaignPlannerTest` + `FormatFatigueAnalyzerTest` |
| O render_gestor vigentes | `RenderStatusServiceTest` (state machine) |

Data-dependent smoke assertions (exact counts over the legacy matrix:
21+ vault pieces, 6/6 packages, 18 covers, voice counts) are not
ported literally: they assert properties of one specific legacy
checkout, and the Kotlin suites pin the same behaviors on controlled
fixtures instead.

## Tasks

| ID | Specs | Route | Status | Evidence |
|---|---|---|---|---|
| T1 | mapping + gap assertions | inline | done | This document; inventory-size and determinism assertions added to `ManualInventoryTest`, `BrollAdvisorTest`, `CalendarPlannerTest` |
| T2 | CI | inline | done | PR #114 squash `390ba4d`; main CI 48955557206 success |

## Log

L1 (assistant): Twenty-eighth Phase 6 parity unit — closes the last three PLAN §16.2 rows (smoke ports). Also closes `parity-radar-topics.md` T3 (PR #112; main CI 48952084100) and `parity-livesources.md` T3 (PR #111; main CI 48950194613).
