# 14. The MD file of a prompt is stored as text in an operation

**Context.** A prompt can have an MD file with long instructions (AI-8), and it has to be on every device. PDFs, pictures and recordings are files of their own in OneDrive, and the operations only name them. An older version of the app removes files from OneDrive that nothing it knows is using.

**Decision.** The text of the MD file is inside a new kind of operation (`PromptFile`, 28), next to the prompt. Text and file that are saved together are one commit. Only UTF-8 up to 500 KB is accepted, and the text is kept exactly, with its line ends and byte order mark.

**Consequences.** Sync, mobile data rules, backups and restoring work as for every other change. Version 3.1.1 and older keep the operation without showing the file, and show it after their update (decision 9). Every saved version of the file stays in the history of changes, which is small for texts of this size.
