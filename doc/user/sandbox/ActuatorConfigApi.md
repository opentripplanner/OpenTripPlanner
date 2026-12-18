# Actuator Config API

The actuator config API reports the configuration OTP is running with: `otp-config.json`,
`build-config.json` and `router-config.json`. The main use-case is to help debug and support OTP
deployments, where the configuration is spread over files, environment variables and the config
embedded in the graph.

The report is the configuration **as it is read: variables like `${VAR}` are not resolved**, so a
secret injected with a variable is not reported. A value written in plain text in a config file is
reported as it is. Still, the report reveals how your deployment is set up, so turn it on only where
it is needed, and do not expose the endpoint to the public.

## Contact Info

- Entur, Norway

## Changelog

- 2026-12-03: Initial version of the actuator config API.

## Documentation

This module mounts an endpoint for the report under `otp/actuators/config`. If the `ActuatorAPI` is
served on its own port (`--actuatorPort`), the report is served on that port only, together with the
Actuator API. Otherwise it is served on the main port.

- [/otp/actuators/config](http://localhost:8080/otp/actuators/config) All three files in one JSON
  document.
- [/otp/actuators/config/otp-config.json](http://localhost:8080/otp/actuators/config/otp-config.json)
- [/otp/actuators/config/build-config.json](http://localhost:8080/otp/actuators/config/build-config.json)
- [/otp/actuators/config/router-config.json](http://localhost:8080/otp/actuators/config/router-config.json)

The `${file:NAME}` and `${env:NAME}` directives are replaced before the config is parsed, so the
inserted text is reported. Use `${VAR}` for secrets, see
[System environment and project information substitution](../Configuration.md#system-environment-and-project-information-substitution).
The build-config and router-config are the ones OTP uses, also when they are loaded from the graph.

### Configuration

The actuator config API is turned _off_ by default. To turn it on enable the `ActuatorConfigApi`
feature.

```json
// otp-config.json
{
  "otpFeatures": {
    "ActuatorConfigApi": true
  }
}
```
