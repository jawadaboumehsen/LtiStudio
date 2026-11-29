# Dump.f2fs Tool Reference

## Metadata
- **Executable**: `dump.f2fs`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `2f3976bb7241408afec0d638e979ea7e0d78bca3fcd9491a6501f8b5eba6d29f`

## Commands
### `execute`
Dump F2FS superblock metadata or extract image tree

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-f` | `force` | `BOOLEAN` | Do not prompt before dumping |
| `-r` | `fromRoot` | `BOOLEAN` | Dump out from the root inode |
| `-o` | `outputDir` | `STRING` | Dump inodes to given directory path |
| `-L` | `preserveLinks` | `BOOLEAN` | Preserve symlinks |
| `-P` | `preserveModeOwner` | `BOOLEAN` | Preserve mode/owner/group for dumped inode |
| `-y` | `yes` | `BOOLEAN` | Force / answer yes without prompting |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `image` | `STRING` | `true` | F2FS image path |
