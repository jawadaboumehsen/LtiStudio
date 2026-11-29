# Dpkg-query Tool Reference

## Metadata
- **Executable**: `dpkg-query`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `cc2a19017c37132e4ad46c1fbddea6472262d0a62a0b8585c383706c20005ea1`

## Commands
### `execute`
Query the dpkg database

- **Subcommand argv path**: `_self`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-W` | `show` | `BOOLEAN` | Show information on package(s) |
| `-f=` | `showFormat` | `STRING` | Use alternative output format |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `packages` | `STRING` | `false` | Package names to query |

## Compatibility and Quirks
### Explicit Exclusions
- --admindir
- --load-avail
- --no-pager
- --root
