# E2fsck Tool Reference

## Metadata
- **Executable**: `e2fsck`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `c69c6315f602d389821b3a1dab1308618616259400f2cf5d997243c4a83c284c`

## Commands
### `execute`
Check an ext2/ext3/ext4 filesystem image

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-f` | `force` | `BOOLEAN` | Force check even if filesystem seems clean |
| `-fn` | `forceNoModify` | `BOOLEAN` | Force check without making filesystem changes |
| `-n` | `noModify` | `BOOLEAN` | Open filesystem read-only and answer no to all questions |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `device` | `STRING` | `true` | Filesystem image path |
