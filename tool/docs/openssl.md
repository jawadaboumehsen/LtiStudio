# Openssl Tool Reference

## Metadata
- **Executable**: `openssl`
- **Platform Support**: `linux-x86_64`
- **Default Risk**: `HOST_WRITE`
- **Default Timeout**: `30s`
- **Source Revision**: `HEAD`
- **Binary SHA-256**: `b4f547c0f16272d1cc7f870330a6f2c243710c335e7a99c734ff7a0c6fdb2503`

## Commands
### `genpkey`
Generate a private key

- **Subcommand argv path**: `genpkey`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-algorithm` | `algorithm` | `STRING` | Public key algorithm (e.g. RSA) |
| `-out` | `outFile` | `STRING` | Output key file path |
| `-pkeyopt` | `pkeyopt` | `STRING` | Public key algorithm option (opt:value) |

### `genrsa`
Generate an RSA private key

- **Subcommand argv path**: `genrsa`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-out` | `outFile` | `STRING` | Output key file path |

#### Positional Arguments
| Argument | Type | Required | Description |
|---|---|---|---|
| `numbits` | `STRING` | `true` | Key size in bits (e.g. 2048) |

### `pkcs8`
PKCS#8 format private key conversion tool

- **Subcommand argv path**: `pkcs8`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-in` | `inFile` | `STRING` | Input key file path |
| `-nocrypt` | `nocrypt` | `BOOLEAN` | Use or expect unencrypted private key |
| `-out` | `outFile` | `STRING` | Output file path |
| `-outform` | `outform` | `STRING` | Output format (DER, PEM) |
| `-topk8` | `topk8` | `BOOLEAN` | Output PKCS#8 file (traditional format input) |

### `pkey`
Public/private key processing tool

- **Subcommand argv path**: `pkey`
- **Risk Override**: `READ_ONLY`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-in` | `inFile` | `STRING` | Input key file path |
| `-noout` | `noout` | `BOOLEAN` | Don't output encoded version of the key |
| `-out` | `outFile` | `STRING` | Output file path |
| `-outform` | `outform` | `STRING` | Output format (DER, PEM) |
| `-pubout` | `pubout` | `BOOLEAN` | Output public key |
| `-text` | `text` | `BOOLEAN` | Print key components in text |

### `req`
PKCS#10 certificate request and self-signed X.509 certificate generator

- **Subcommand argv path**: `req`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-days` | `days` | `STRING` | Number of days to certify certificate for |
| `-key` | `key` | `STRING` | Private key file to sign with |
| `-new` | `newReq` | `BOOLEAN` | Generate a new certificate request |
| `-out` | `outFile` | `STRING` | Output certificate file path |
| `-subj` | `subj` | `STRING` | Certificate subject line |
| `-x509` | `x509` | `BOOLEAN` | Output an X.509 structure instead of a cert request |

### `rsa`
RSA key processing utility

- **Subcommand argv path**: `rsa`
- **Risk Override**: `READ_ONLY`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-check` | `check` | `BOOLEAN` | Verify consistency of RSA key |
| `-in` | `inFile` | `STRING` | Input key file path |
| `-noout` | `noout` | `BOOLEAN` | No key output |

### `x509`
Certificate display and signing utility

- **Subcommand argv path**: `x509`
- **Risk Override**: `READ_ONLY`

#### Command Options
| Option | Property Name | Type | Description |
|---|---|---|---|
| `-fingerprint` | `fingerprint` | `BOOLEAN` | Print the certificate digest |
| `-in` | `inFile` | `STRING` | Input certificate file path |
| `-noout` | `noout` | `BOOLEAN` | No certificate output |
| `-sha256` | `sha256` | `BOOLEAN` | Use SHA-256 digest |
