# Mv Tool Reference

## Metadata
- **Executable**: `mv`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `c5ef5f09e99844e7c49049d78ed26e23ff0e8b65a04da9ac2d62164882b9945e`

## Commands
### `execute`
Move or rename files and directories

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--` | `endOfOptions` | `BOOLEAN` | Mark end of options before paths |
| `-f` | `force` | `BOOLEAN` | Do not prompt before overwriting |
| `-n` | `noClobber` | `BOOLEAN` | Do not overwrite an existing file |
| `-T` | `noTargetDirectory` | `BOOLEAN` | Treat destination as a normal file |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `paths` | `STRING` | `false` | Source and destination paths |

## Compatibility and Quirks
### Explicit Exclusions
- --backup
- --context
- --debug
- --force
- --interactive
- --no-clobber
- --no-copy
- --no-target-directory
- --strip-trailing-slashes
- --suffix
- --target-directory
- --update
- --verbose
- -S
- -T
- -Z
- -f
- -i
- -n
- -t
- -v
