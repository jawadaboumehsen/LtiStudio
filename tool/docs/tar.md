# Tar Tool Reference

## Metadata
- **Executable**: `tar`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `3ee2c3c0b4dd9aacebfd2f0fbae44bad36348203acff78a44888dd58c05f811c`

## Global Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--group=` | `group` | `STRING` | Force NAME as group for added files |
| `--mtime=` | `mtime` | `STRING` | Set mtime for added files from DATE-OR-FILE |
| `--numeric-owner` | `numericOwner` | `BOOLEAN` | Always use numbers for user/group names |
| `--owner=` | `owner` | `STRING` | Force NAME as owner for added files |
| `--sort=` | `sort` | `STRING` | Sort directory entries according to ORDER |

## Commands
### `execute`
Create, inspect, or extract tar archives

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-cf` | `createFile` | `STRING` | Create a new archive at file path |
| `-C` | `directory` | `STRING` | Change to directory before operating |
| `-xf` | `extractFile` | `STRING` | Extract files from archive path |
| `-H` | `format` | `STRING` | Create archive of the given format (e.g. ustar) |
| `-tf` | `listFile` | `STRING` | List contents of archive path |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `members` | `STRING` | `false` | Archive members or source paths |
