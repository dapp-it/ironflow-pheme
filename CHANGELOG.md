# Changelog

What each version brings, newest first. A version is released when its signed tag `v<version>` is in this repository.

## 2.1.0

The first release, `de.dappit:iron-common-logging`:

- the wire-logger floor: in a program that arms it, the loggers named in `WireLoggerFloor.FLOORED`, and those a program adds
  with `<floored>`, print nothing below INFO. The README names each of them, the client it belongs to, and what the floor does
  not cover;
- an answer for every request of a reactive web program within a limit: a request on which nothing happens for 55 seconds is
  ended with 503. `app.web.answer-within` sets another limit, and no value turns it off;
- a count of the faults that end a program's work unheard, `iron.program.fault`;
- the installer of Logback's OpenTelemetry appender.

Nothing in it is certified.
