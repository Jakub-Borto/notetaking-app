# 0012 Grading open answers

**Context.** Open answers are graded by Claude Haiku 5.5 through Anthropic's Messages API (STUDY.md, section 13). The key belongs to the user and must stay on the device. Checked against the documentation in December 2026.

**Decision.**

- *No SDK.* The official Java SDK 3.27.0 is a 58 MB file and brings Jackson, Kotlin reflection and more, for one kind of request. The whole laptop app is 105 MB. `data/grading` uses the HTTP client that OneDrive uses already, about 100 lines. If the app ever needs more of the API than this, use the SDK instead.
- *Model, price and version in one place.* `Grading.MODEL`, `DOLLARS_IN`, `DOLLARS_OUT`; the header `anthropic-version: 2026-10-21` in `HaikuGrader`.
- *Structured output* with `output_config.format`. Every point is a field of its own, so none can be left out. Capitals of fixed values are not guaranteed for this model, so they are compared without them. `effort` is `low`, and thinking blocks before the text are skipped.
- *The app calculates the score* (`Scoring`), so the same marks always give the same score.
- *Saved first.* The answer is an operation before anything is sent. The grade is another one. An answer that was sent and has no grade is found again after a crash, because it has no score.
- *Who grades.* The device on which the answer was given, so that no answer is graded twice.
- *Problems.* Temporary ones (no connection, 408, 409, 429, 5xx, or `x-should-retry: true`) are tried three times, then again after 30 seconds, 2, 10 and 30 minutes, and when the app is used again. A wrong key, no credit and a refused request stop this until the user does something. A refusal by the model or an incomplete grade is never sent again: the user gives the score. Anthropic does not document a code for "no credit" that is always there, so for other refusals its own words are shown.
- *The key.* In the same encrypted store as the client ID. It is read from there for every request and kept nowhere else. Redirects are not followed, so it can only reach Anthropic. It is cut out of messages before they are shown.

**Consequences.** When Anthropic changes the API, `HaikuGrader` has to be changed by hand. Answers that wait on a device without a key wait until it has one, or until the user gives the score in Study.
