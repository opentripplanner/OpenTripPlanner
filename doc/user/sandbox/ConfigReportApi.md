# Config Report API

The config report API reports the configuration OTP is running with: `otp-config.json`,
`build-config.json` and `router-config.json`. The main use-case is to help debug and support OTP
deployments, where the configuration is spread over files, environment variables and the config
embedded in the graph.

**Sensitive values are masked**, see below. Still, the report reveals how your deployment is set up,
so turn it on only where it is needed, and do not expose the endpoint to the public.

## Contact Info

- Entur, Norway

## Changelog

- 2026-12-03: Initial version of the config report API.

## Documentation

This module mounts an endpoint for the report under `otp/report/config`:

- [/otp/report/config](http://localhost:8080/otp/report/config) All three files in one JSON
  document.
- [/otp/report/config/otp-config.json](http://localhost:8080/otp/report/config/otp-config.json)
- [/otp/report/config/build-config.json](http://localhost:8080/otp/report/config/build-config.json)
- [/otp/report/config/router-config.json](http://localhost:8080/otp/report/config/router-config.json)

The report is the configuration _after_ environment variables (`${VAR}`) are inserted and, for
build-config and router-config, after the config embedded in the graph is applied.

### Configuration

The config report API is turned _off_ by default. To turn it on enable the `ConfigReportApi`
feature.

```json
// otp-config.json
{
  "otpFeatures": {
    "ConfigReportApi": true
  }
}
```

### Masking of sensitive values

Masked values are replaced with `********`. The masking is done in three layers:

1. **Sensitive parameters.** Parameters that can hold a secret are marked `sensitive()` in the
   config code, and are always masked. This is passwords, access keys, client credentials, HTTP
   headers, connection strings and host names. Developers: use `ParameterBuilder.sensitive()` on
   any new parameter that may hold a credential or a host name. A unit test fails for parameters
   with a name that looks like a secret and are not marked.
2. **Unknown parameters.** Parameters OTP does not know about, and nodes which are not parsed by
   OTP (like the `fares` config), are masked since we cannot tell what they hold.
3. **URLs.** Every text value that is a URL (`https://...`, `gs://...`, `file:/...`) is masked
   entirely, no matter which parameter holds it. A URL can hold a credential in the user-info, the
   query or the path, and even the host name is sensitive in some deployments.

There is no configuration of the masking. The config file is parsed by OTP; the report cannot tell
if a value comes from an environment variable (`${VAR}`), so a secret injected into a parameter
that is not marked sensitive is reported. Report such a parameter, so it can be marked.
