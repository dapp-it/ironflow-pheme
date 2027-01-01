# Changelog

What each version brings, newest first. A version is released when its signed tag `v<version>` is in this repository.

## 2.1.1

- An answer has begun when its first byte is on the wire. Until then the request is within its limit, whatever the program is
  doing for it.
- The 503 carries headers of its own only, with `Cache-Control: no-store`. It has two seconds to be sent; then the connection is
  closed.
- The line `event=request.unanswered` is written once it is known what became of the 503, and says it: sent, not sent, or the
  caller was gone.
- The limit holds on a management port of its own (`management.server.port`) too.
- The floor covers the nested classes of a logger it names: `com.example.Client` covers `com.example.Client$Wire`.
- `<floored>` takes letters, digits, `_`, `-` and `$`, in parts with a dot between them. Anything else, and a variable that has
  no value, stops Spring Boot at the start.
- A floor that is not the first `<turboFilter>` says so in a warning of Logback's status.
- A value from outside stays on one line of the log, whichever sign for a new line it holds.
- The README says what the bridge from `java.util.logging` does with CONFIG.

No class and no method that a program can call has changed.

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
