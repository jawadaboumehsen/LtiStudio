# Fusermount3 Tool Reference

## Metadata
- **Executable**: `fusermount3`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `d278775c1528dd32efc85c2cb322423ee93aa8dcf76aaa595f7022d427910704`

## Commands
### `execute`
Unmount a FUSE filesystem

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-z` | `lazy` | `BOOLEAN` | Lazy unmount |
| `-q` | `quiet` | `BOOLEAN` | Quiet mode |
| `-u` | `unmount` | `BOOLEAN` | Unmount filesystem |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `mountpoint` | `STRING` | `true` | Mounted directory path |
