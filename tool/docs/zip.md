# Zip Tool Reference

## Metadata
- **Executable**: `zip`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `7e79c60c3d1e182664a1bce9a70a13462e5da4a087ae5aa75950695ce7431b0a`

## Commands
### `execute`
Package and compress (archive) files

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-x` | `exclude` | `STRING` | Exclude the following names |
| `-j` | `junkPaths` | `BOOLEAN` | Junk directory names (store just file names) |
| `-1` | `level1` | `BOOLEAN` | Compress faster (level 1) |
| `-2` | `level2` | `BOOLEAN` | Compression level 2 |
| `-3` | `level3` | `BOOLEAN` | Compression level 3 |
| `-4` | `level4` | `BOOLEAN` | Compression level 4 |
| `-5` | `level5` | `BOOLEAN` | Compression level 5 |
| `-6` | `level6` | `BOOLEAN` | Compression level 6 |
| `-7` | `level7` | `BOOLEAN` | Compression level 7 |
| `-8` | `level8` | `BOOLEAN` | Compression level 8 |
| `-9` | `level9` | `BOOLEAN` | Compress better (level 9) |
| `-X` | `noExtra` | `BOOLEAN` | Do not save extra file attributes |
| `-r` | `recursePaths` | `BOOLEAN` | Recurse into directories |
| `-0` | `store` | `BOOLEAN` | Store only (compression level 0) |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `zipfile` | `STRING` | `true` | Output ZIP archive path |
| `files` | `STRING` | `false` | Input files or directories |
