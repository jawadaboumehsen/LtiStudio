# Sdat2img.py Tool Reference

## Metadata
- **Executable**: `sdat2img.py`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `2ff16c1a3e922f6223908b54d80377f4816269d59976c3448d300a43df3ad9b6`

## Commands
### `execute`
Convert Android sparse dat + transfer list to raw ext4/erofs/f2fs image

- **Subcommand argv path**: `_self`

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `transferList` | `STRING` | `true` | Path to <partition>.transfer.list |
| `newDat` | `STRING` | `true` | Path to <partition>.new.dat |
| `outImage` | `STRING` | `false` | Optional output raw .img path |
