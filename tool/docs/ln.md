# Ln Tool Reference

## Metadata
- **Executable**: `ln`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `059a363e62adcc10e14e55b5c82df6945509303eb32370b02c461311329ad261`

## Commands
### `execute`
Make links between files

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-f` | `force` | `BOOLEAN` | Remove existing destination files |
| `-n` | `noDereference` | `BOOLEAN` | Treat LINK_NAME as normal file if it is a symlink to directory |
| `-s` | `symbolic` | `BOOLEAN` | Make symbolic links instead of hard links |
| `-sfn` | `symbolicForceNoDereference` | `BOOLEAN` | Create symlink, force overwrite, do not dereference target dir |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `target` | `STRING` | `true` | Link target |
| `linkName` | `STRING` | `false` | Link name or directory |

## Compatibility and Quirks
### Explicit Exclusions
- --backup
- --force
- --interactive
- --logical
- --no-dereference
- --no-target-directory
- --physical
- --relative
- --suffix
- --symbolic
- --target-directory
- --verbose
- -L
- -P
- -S
- -T
- -f
- -i
- -n
- -r
- -s
- -t
- -v
