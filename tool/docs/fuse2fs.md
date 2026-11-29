# Fuse2fs Tool Reference

## Metadata
- **Executable**: `fuse2fs`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `b6a21e77aaecea4475c67780bbcc549a4837b7a53c4f6907fcaea9371a36cfa4`

## Commands
### `execute`
Mount an ext2/ext3/ext4 filesystem via FUSE

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-o` | `mountOptions` | `STRING` | Comma-separated mount options (e.g. ro,fakeroot) |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `image` | `STRING` | `true` | Filesystem image path |
| `mountpoint` | `STRING` | `true` | Mount directory path |
