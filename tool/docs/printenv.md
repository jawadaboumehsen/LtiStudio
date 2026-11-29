# Printenv Tool Reference

## Metadata
- **Executable**: `printenv`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `7522ab6ff863af560dc7ffc55e534d75b828c36972a60016a85db25a66d8c2de`

## Commands
### `execute`
Print all or part of environment

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `variable` | `STRING` | `false` | Environment variable name |

## Compatibility and Quirks
### Explicit Exclusions
- --null
- -0
