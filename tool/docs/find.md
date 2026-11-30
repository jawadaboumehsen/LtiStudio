# Find Tool Reference

## Metadata
- **Executable**: `find`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `ac1ea1c5391de921aca1572f1bf25d03707beb3887b27c16a5b4948fd553941b`

## Commands
### `execute`
Search for files in a directory hierarchy

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-delete` | `delete` | `BOOLEAN` | Delete matched files or empty directories |
| `-type` | `entryType` | `STRING` | Filter by file type (f, d, l) |
| `-maxdepth` | `maxdepth` | `STRING` | Descend at most N directory levels |
| `-mindepth` | `mindepth` | `STRING` | Do not apply tests at levels less than N |
| `-name` | `name` | `STRING` | Filter by filename glob pattern |
| `-print` | `printMatches` | `BOOLEAN` | Print matched paths |
| `-printf` | `printfFormat` | `STRING` | Print formatted metadata to stdout |
| `-quit` | `quit` | `BOOLEAN` | Exit immediately after matching |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `rootPath` | `STRING` | `true` | Starting directory path |
| `expression` | `STRING` | `false` | Additional find expression tokens (predicates, -o, -exec) |
