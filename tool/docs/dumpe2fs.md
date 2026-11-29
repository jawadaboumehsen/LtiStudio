# Dumpe2fs Tool Reference

## Metadata
- **Executable**: `dumpe2fs`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `a4546512b79b3dcbfa50ea68208a935f6e9c5abe1178014c0414e27ab7702862`

## Commands
### `execute`
Dump ext2/ext3/ext4 superblock information

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-h` | `headerOnly` | `BOOLEAN` | Only display superblock information |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `device` | `STRING` | `true` | Filesystem image or device path |
