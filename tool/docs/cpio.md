# Cpio Tool Reference

## Metadata
- **Executable**: `cpio`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `d342b752fcab2d8d6af40a548bcd6ba096ab34c52c53b608618f55950734ffe5`

## Global Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-o` | `create` | `BOOLEAN` | Run in copy-out mode |
| `-D` | `directory` | `STRING` | Change to directory DIR |
| `-i` | `extract` | `BOOLEAN` | Run in copy-in mode |
| `-H` | `format` | `STRING` | Use given archive FORMAT (e.g. newc) |
| `-itv` | `listVerbose` | `BOOLEAN` | Extract/list table of contents verbosely |
| `--numeric-uid-gid` | `numericUidGid` | `BOOLEAN` | In copy-in mode, show numeric UID and GID |

## Commands
### `execute`
Copy files to and from cpio archives

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `positionalArgs` | `STRING` | `false` | Additional operands |
