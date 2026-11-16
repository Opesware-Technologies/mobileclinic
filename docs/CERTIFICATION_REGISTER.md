# Certification register

> **VERIFICATION REQUIRED BEFORE CERTIFICATION.** Rules below were written by the build agent from the cited published standards WITHOUT access to the licensed or printed text and have NOT been checked against it.
> A named clinical or finance authority must compare each rule, threshold and citation to the source and correct any divergence before the module flag is switched on.

Status `pending` = implemented from the cited standard and covered by golden-vector tests, not yet independently certified. All module flags default OFF.

| Rule | Standard | Version | Source | Implemented in | Module | Flag | Certification status |
|---|---|---|---|---|---|---|---|
| Straight-line depreciation: (cost - residual) / useful life; accumulated capped at the depreciable amount | IAS 16 Property, Plant and Equipment, paras 50-62 | IFRS Foundation, as amended | IFRS Foundation | BudgetingTreasuryAssetsInstruments `straight_line_depreciation` | budgeting_treasury_assets (56) | api.budgeting_treasury_assets | pending |
| Diminishing-balance depreciation with fixed rate 1 - (residual/cost)^(1/life) | IAS 16 para 62 | IFRS Foundation, as amended | IFRS Foundation | BudgetingTreasuryAssetsInstruments `declining_balance_depreciation` | budgeting_treasury_assets (56) | api.budgeting_treasury_assets | pending |
| Budget variance = actual - budget; adverse when expense over or income under budget | IPSAS 24 Presentation of Budget Information | IPSASB 2006 | IPSASB | BudgetingTreasuryAssetsInstruments `budget_variance` | budgeting_treasury_assets (56) | api.budgeting_treasury_assets | pending |
