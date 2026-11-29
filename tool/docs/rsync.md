# Rsync Tool Reference

## Metadata
- **Executable**: `rsync`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `6b4fb867cb49d0332b72b234656311c807ab68b0537905fda7a3e7481a139f16`

## Commands
### `execute`
Synchronize files and directories

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-a` | `archive` | `BOOLEAN` | Archive mode (recursive, preserve links/perms/times/owners) |
| `--delete` | `delete` | `BOOLEAN` | Delete extraneous files from destination directory |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Source(s) and destination path |
