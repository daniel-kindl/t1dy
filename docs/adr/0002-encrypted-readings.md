# 0002: Room 3 on SQLCipher for the readings

Status: accepted, 2026-12-30
Requirements: R-003, R-012, R-026, R-043, Q6

## Decision

- Room 3 with the SQLCipher driver of Zetetic. The database has a random 256-bit
  key, used directly, so no slow key derivation runs at the start.
- The key is in a file that an Android Keystore key encrypts with AES-256-GCM.
  The file is in the no-backup folder. Backup and device transfer are off.
- Readings are stored in mg/dL as received. Source and sample time are the
  primary key, and a repeated reading does not change the stored one.
- A database that its key does not open is renamed, never overwritten, and T1Dy
  starts an empty one. Its key is kept too.

## Alternatives

- Only the file encryption of Android: R-043 asks for an encrypted database, and
  a copied file would be readable.
- Room 2: works too, but Room 3 has the driver interface that SQLCipher supports
  directly, and gets the new features.
- Jetpack Security (`EncryptedFile`): deprecated.

## Consequences

- The native library makes the app a few MB larger.
- Readings are lost with the phone until encrypted backups exist (R-011).
- T1Dy does not say yet that a database was set aside, and quarantined samples
  are stored but not listed. Both need the diagnostics screen (R-038, R-043).

Revisit when: backups or the first migration are built.
