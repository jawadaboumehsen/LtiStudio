# Printf Tool Reference

## Metadata
- **Executable**: `printf`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `READ_ONLY`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `e6b0e5cee964f1bbee2111700cabb1b1c9d15821b062f197dd8efa2993d202ab`

## Commands
### `execute`
Format and print data

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `format` | `STRING` | `true` | Format string |
| `formatArgs` | `STRING` | `false` | Values for format specifiers |
