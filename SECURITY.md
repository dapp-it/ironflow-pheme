# Security policy

## Reporting a vulnerability

Please do not report a security problem in a public issue, discussion or pull request: those are visible to everyone
before a fix exists.

Report it through GitHub's private vulnerability reporting instead: on this repository's page, open the
**Security and quality** tab (on some pages it is called **Security**) and choose **Report a vulnerability**. Only you
and the maintainers of this repository see the report. When a fix ships, the report can become a published security
advisory. GitHub describes the steps in
[Privately reporting a security vulnerability](https://docs.github.com/en/code-security/security-advisories/guidance-on-reporting-and-writing-information-about-vulnerabilities/privately-reporting-a-security-vulnerability).

## What helps us

- what an attacker gains, and under which conditions;
- the smallest steps that show it;
- the commit or release you tested;
- whether the problem is already known anywhere in public.

## Scope

This repository: a logger named in `WireLoggerFloor.FLOORED`, or in a program's own `<floored>` element, that prints
anything below INFO although the program arms the floor; a request the library leaves without an answer, or answers with more than the request's id; a line this
library logs that holds a credential or a person's data; an auto-configuration that runs where its conditions say it does
not; and a workflow, scanner or hook of this repository that runs more, or with more rights, than it says. A problem in
another Iron-Flow repository is reported in that repository. A problem in a third-party library goes to that
library's maintainers; tell us as well if an Iron-Flow repository is affected.

A client that is not on the floor's list is not covered, and the [README](README.md#the-loggers-it-floors) says what else
passes. If a client of the README's table prints a token, a secret or a body below INFO under a name that is not on the list,
report it here too: the list then needs that name.

## Supported versions

Only the latest release receives security fixes. A version is released when its signed tag `v<version>` is in this
repository.
