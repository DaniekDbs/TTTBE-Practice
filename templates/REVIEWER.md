# Import contract

Use only material you have permission to process. Keep it in app-private storage or a private `private-bank/` directory; do not commit it. Templates are blank by design. There is no clinical content in the APK supply chain.

Each JSON array entry uses the CSV column names. Provide `choices` as an ordered array of distinct strings. In a spreadsheet cell, paste the JSON array; the spreadsheet should handle CSV quoting. `answer` is a verified 1-based integer. Do not fill it with a guess. `id` is stable across editions, and `version` increases when content changes. The source field includes the title and edition; `location` is the page/item number. Include the rationale’s own source in `rationaleSource`.

Categories are `Publisher practice`, `Verified past PNLE item` (requires `originEvidence`) and `Other authorized material`. `Nonclinical test fixture` is for testing only. Set `topic` and one of Remember, Understand, Apply, Analyze, Evaluate, Create. Use a shared `groupId`, identical `scenario`, and distinct positive `groupOrder` for linked items; use blank group ID and zero order for standalone items.

Staging never approves an item. In **Bank → Review queue**, check the original page, exact choice order, verified answer, rationale and citation, topic, cognitive level and any linked situation before approval. An unchanged reimport is safe. A conflicting record under the same ID/version fails the batch; use a higher version and review again. When text or a required figure is missing, hold the item out of the bank. The PDF worksheet shows the page and offers selectable text on supported Android 15+ builds. A scan requires manual transcription; OCR is not implemented.
