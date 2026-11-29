# Checkvintf Tool Reference

## Metadata
- **Executable**: `checkvintf`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `cb3ab3564cb8dd2b6786b37824bfa6aaf48e7a061fd5bed62b437fbbef0ffe3d`

## Global Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--check-compat` | `checkCompat` | `BOOLEAN` | Check compatibility for files under root directory |
| `--dirmap` | `dirmap` | `STRING` | Map partition to directory |
| `--kernel` | `kernel` | `STRING` | Specify kernel version and config path |
| `--property` | `property` | `STRING` | Specify sysprop key=value pair |
| `--rootdir=` | `rootdir` | `STRING` | Specify root directory for all metadata |

## Commands
### `execute`
Check VINTF compatibility metadata

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `positionalArgs` | `STRING` | `false` | Additional operands |

## Compatibility and Quirks
### Explicit Exclusions
- --check-one
- --dump-file-list
- --rootdir
- -D
- -c
