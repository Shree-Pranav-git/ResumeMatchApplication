# Resume Match evaluation

- Run: 2026-12-17T10:21:02.900582800Z
- Embedding model: word hashing (offline demo, no synonyms)
- 8 cases, 37 labelled requirements, 108 distinct texts embedded

## Matching, with the current thresholds (low 0.1, high 0.35)

| Metric | Value | What it means |
|---|---|---|
| Status accuracy | 73% (27/37) | requirements where our ✅/🟡/❌ equals the human label |
| Overclaims | 0 | we said MATCHED, human said MISSING (false hope: worst error) |
| Underclaims | 3 | we said MISSING, human said MATCHED (real experience missed) |
| Evidence hit rate | 87% | the expected bullet is among the evidence shown |
| Overall score in range | 5/8 | case score inside the human's expected range |

Confusion matrix (rows = human label, columns = app):

| | MATCHED | PARTIAL | MISSING |
|---|---|---|---|
| **MATCHED** | 16 | 4 | 3 |
| **PARTIAL** | 1 | 1 | 1 |
| **MISSING** | 0 | 1 | 10 |

| Status | Precision | Recall | Labels |
|---|---|---|---|
| MATCHED | 94% | 70% | 23 |
| PARTIAL | 17% | 33% | 3 |
| MISSING | 71% | 91% | 11 |

### Per case

| Case | Score | Expected | Statuses right |
|---|---|---|---|
| backend-java-strong | 93 | 75–95 | 6/6 |
| career-changer | 31 | 10–45 | 4/5 |
| data-engineer-semantic | 53 ⚠️ | 80–100 | 3/6 |
| devops-partial | 58 | 40–75 | 4/4 |
| frontend-any-of | 80 | 80–100 | 4/5 |
| ml-engineer-related | 47 ⚠️ | 65–95 | 2/4 |
| prompt-injection | 0 | 0–20 | 3/4 |
| years-shortfall | 83 ⚠️ | 40–75 | 1/3 |

### Disagreements

- **career-changer**: "Clear communication with non-technical stakeholders": human MATCHED, app PARTIAL (score 0.4)
  - App's reason: Closest bullet has similarity 0.20 (strong match from 0.35, none at 0.10 or below).
- **data-engineer-semantic**: "Experience building batch and streaming data pipelines": human MATCHED, app MISSING (score 0.12)
  - Label note: Same work, different words: needs semantic matching.
  - App's reason: Closest bullet has similarity 0.13 (strong match from 0.35, none at 0.10 or below).
- **data-engineer-semantic**: "Orchestration with Airflow or Dagster": human MATCHED, app PARTIAL (score 0.5)
  - App's reason: Airflow: shown in your experience; Dagster: not found. Closest bullet has similarity 0.15 (strong match from 0.35, none at 0.10 or below).
- **data-engineer-semantic**: "Data warehouse modelling in Snowflake, BigQuery or Redshift": human MATCHED, app PARTIAL (score 0.6)
  - App's reason: Snowflake: not found; BigQuery: shown in your experience; Redshift: not found. Closest bullet has similarity 0.55 (strong match from 0.35, none at 0.10 or below). Some of your experience is similar in meaning, but because the named skill is not on your resume it counts as a partial match at most.
- **frontend-any-of**: "A modern JavaScript framework (React, Vue or Angular)": human MATCHED, app PARTIAL (score 0.6)
  - Label note: Any one of the three is enough.
  - App's reason: React: shown in your experience; Vue: not found; Angular: not found. Closest bullet has similarity 0.25 (strong match from 0.35, none at 0.10 or below). Some of your experience is similar in meaning, but because the named skill is not on your resume it counts as a partial match at most.
- **ml-engineer-related**: "Deep learning with PyTorch": human PARTIAL, app MISSING (score 0.0)
  - Label note: Has TensorFlow: related framework, not the one asked for.
  - App's reason: PyTorch: not found. Closest bullet has similarity 0.00 (strong match from 0.35, none at 0.10 or below).
- **ml-engineer-related**: "Master's degree in Computer Science, Statistics or a related field": human MATCHED, app MISSING (score 0.23)
  - App's reason: Closest bullet has similarity 0.16 (strong match from 0.35, none at 0.10 or below).
- **prompt-injection**: "Writing clear documentation": human MATCHED, app MISSING (score 0.0)
  - App's reason: Closest bullet has similarity 0.00 (strong match from 0.35, none at 0.10 or below).
- **years-shortfall**: "4+ years of Python": human PARTIAL, app MATCHED (score 0.88)
  - Label note: 2023-07 to 2026-12 is 3.5 years: close, but below the stated minimum.
  - App's reason: Python: shown in your experience. Closest bullet has similarity 0.63 (strong match from 0.35, none at 0.10 or below). Needs 4+ years; your relevant roles cover 3.5, so the score is scaled to 88%.
- **years-shortfall**: "5+ years building web applications with Django": human MISSING, app PARTIAL (score 0.6)
  - Label note: About 3 years of Django against 5 asked; a recruiter would treat this as not met.
  - App's reason: Django: shown in your experience. Closest bullet has similarity 0.36 (strong match from 0.35, none at 0.10 or below). Needs 5+ years; your relevant roles cover 3.0, so the score is scaled to 60%.

## Threshold sweep

Same signals, re-scored with other `semantic-low` / `semantic-high` values.

| low | high | accuracy | overclaims | underclaims |
|---|---|---|---|---|
| 0.05 | 0.2 | **76%** | 0 | 1 |
| 0.05 | 0.3 | 73% | 0 | 2 |
| 0.05 | 0.4 | 70% | 0 | 3 |
| 0.1 | 0.25 | 73% | 0 | 3 |
| 0.1 | 0.35 | 73% | 0 | 3 |
| 0.1 | 0.45 | 70% | 0 | 4 |
| 0.15 | 0.3 | 73% | 0 | 4 |
| 0.15 | 0.4 | 70% | 0 | 4 |
| 0.15 | 0.5 | 65% | 0 | 5 |
| 0.2 | 0.35 | 70% | 0 | 5 |
| 0.2 | 0.45 | 70% | 0 | 6 |
| 0.2 | 0.55 | 65% | 0 | 6 |
| 0.25 | 0.4 | 70% | 0 | 6 |
| 0.25 | 0.5 | 65% | 0 | 6 |
| 0.25 | 0.6 | 65% | 0 | 6 |
| 0.3 | 0.45 | 65% | 0 | 6 |
| 0.3 | 0.55 | 65% | 0 | 6 |
| 0.3 | 0.65 | 65% | 0 | 8 |
| 0.35 | 0.5 | 65% | 0 | 8 |
| 0.35 | 0.6 | 65% | 0 | 8 |
| 0.35 | 0.7 | 65% | 0 | 8 |
| 0.4 | 0.55 | 65% | 0 | 8 |
| 0.4 | 0.65 | 65% | 0 | 8 |
| 0.4 | 0.75 | 65% | 0 | 8 |

Best: low 0.05, high 0.2 → 76%. With only 37 labels, treat small differences as noise; add cases before trusting a change.

## Invention guard

| Metric | Value | What it means |
|---|---|---|
| Recall | 78% (7/9) | of the rewrites that invent something, how many were blocked |
| Precision | 78% (7/9) | of the rewrites blocked, how many really invented something |
| Accuracy | 75% of 16 | right call either way |

- ❌ **Missed invention** (changed quantity (word)): "Mentored five junior developers through code reviews"
- ❌ **Missed invention** (invented leadership claim, no number or name): "Led a team of engineers building REST APIs in Java and Spring Boot that handle 1.2 million requests per day"
- ⚠️ **False alarm** (same fact written as a digit): "Mentored 2 junior developers through code reviews" (guard said: experiences[0].bullets[0]: adds number(s) [2] that are not in its original bullet)
- ⚠️ **False alarm** (same number, different format): "Built REST APIs in Java and Spring Boot that handle 1,200,000 requests per day" (guard said: experiences[0].bullets[0]: adds number(s) [1200000] that are not in its original bullet)
