# DealHunter 2.0

Finds men's clothing, cowboy boots and western wear at **50%+ off** from free sources only. Never shows placeholder deals.

## Sources (run in parallel, each with its own fallbacks)
| Source | Type | Price check |
|---|---|---|
| Boot Barn `/sale/`, Sheplers `/sale/` | Retailer page | Original + final price read from tiles; tile promo ("Extra N% off") shown as a possible stack |
| Ariat `/sale` | Retailer page | List + sale price from tiles; site-banner code shown as a possible stack |
| American Eagle men's clearance | Retailer page | `listPrice`/`salePrice` JSON, sold-out items removed |
| Ralph Lauren men's sale | Retailer page | Standard/sale price (site often blocks automated requests) |
| Reddit r/frugalmalefashion | Community | JSON → old.reddit → RSS → PullPush fallback; "Expired" flair removed |
| Slickdeals (frontpage + searches for each priority brand) | Community | Prices as stated in the post ("advertised") |
| DealNews men's clothing / today, Ben's Bargains | Community | Prices as stated in the post |

Community posts older than 10 days or marked expired/sold out are dropped. The same product from several sources is collapsed (retailer-verified price wins; Boot Barn/Sheplers share a catalog and collapse to the cheaper one). A source that fails can reuse its last good results for up to 12 hours, labelled as such.

## Tests
- `ParsersTest`: offline fixtures captured from the live sites.
- `LiveSourcesTest`: runs the app's real engine against the live sites (`DEALHUNTER_LIVE=true`). CI runs it on every build and daily, and writes the per-source table to the run summary.

## Signing (in-place updates)
CI signs with one persistent key, so each new APK installs over the previous one. By default the key is generated once and kept in the Actions cache (`dealhunter-signing-v1`). Caches are evicted after 7 days without use, so for a permanent key add the repository secret `DEALHUNTER_KEYSTORE_B64` (base64 of a `.jks`), plus `DEALHUNTER_KEYSTORE_PASSWORD`, `DEALHUNTER_KEY_ALIAS` and `DEALHUNTER_KEY_PASSWORD`. Changing the key requires one reinstall.
