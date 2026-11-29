# Mkdir Tool Reference

## Metadata
- **Executable**: `mkdir`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `430c3f949d7d328cd835722f5bbddeac0956fbdfbbb6a197e0abb1def3ed27e2`

## Commands
### `execute`
Create directories

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-p` | `parents` | `BOOLEAN` | Make parent directories as needed without error if existing |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `directories` | `STRING` | `false` | Directories to create |

## Compatibility and Quirks
### Explicit Exclusions
- --context
- --mode
- --parents
- --verbose
- -m
- -p
- -v
