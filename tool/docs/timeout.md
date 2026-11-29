# Timeout Tool Reference

## Metadata
- **Executable**: `timeout`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `12690a043dfd555a6c14ccc1564f5649c18f1762c0d6ff66729948130898ec52`

## Commands
### `execute`
Run a command with a time limit

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `duration` | `STRING` | `true` | Time duration (e.g. 30, 5s) |
| `wrappedCommand` | `STRING` | `true` | Executable to run |
| `wrappedArgs` | `STRING` | `false` | Arguments for wrapped executable |

## Compatibility and Quirks
### Explicit Exclusions
- --foreground
- --kill-after
- --preserve-status
- --signal
- --verbose
- -k
- -s
- -v
