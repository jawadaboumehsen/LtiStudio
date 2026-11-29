# Fsck.f2fs Tool Reference

## Metadata
- **Executable**: `fsck.f2fs`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `2f3976bb7241408afec0d638e979ea7e0d78bca3fcd9491a6501f8b5eba6d29f`

## Commands
### `execute`
Check an F2FS filesystem image

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `--dry-run` | `dryRun` | `BOOLEAN` | Perform read-only dry-run check without modifying image |
| `-f` | `force` | `BOOLEAN` | Force filesystem fix or check |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `image` | `STRING` | `true` | F2FS image path |

## Compatibility and Quirks
### Explicit Exclusions
- --debug-cache
- --dry-run
- --fault_injection
- --fault_type
- --kernel-check
- --no-kernel-check
- --nolinear-lookup
