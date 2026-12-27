# 5. How the apps are installed and updated

**Decision.**
- `update.json` in the newest GitHub release names the version and the SHA-256 of both downloads. It is signed (ECDSA P-256). The apps only know the public key, so nothing else can be installed, not even by someone who controls the releases page.
- The build number is made from the version (1.2.3 is 10203), so versions built here and on GitHub can never be mixed up.
- **Windows:** each version is in `versions/<version>` with its own Java. A small file says which one the .exe starts. Updating replaces that file in one step. The old version stays in memory, starts the new one and waits for a sign that the first screen is there. Otherwise it switches back, returns the database to the backup from before if its format was changed, and does not offer that version again.
- **Android:** the system installs the update, checks the signing key and keeps the data. Going back to an older version is not possible on Android without uninstalling, so it is only offered on Windows.
- The previous version is only offered while it can read the current format of the database.

**Consequences.** Losing `secrets/update-key.pem` means both apps have to be installed by hand once with a new key.
