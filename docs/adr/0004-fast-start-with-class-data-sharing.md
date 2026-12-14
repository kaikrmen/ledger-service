# 4. Fast start with class data sharing

Status: accepted

## Context

On a serverless host the first visitor after a quiet time waits for the JVM to start. Most of that time goes into finding, parsing and checking classes.

## Decision

The image build extracts the Spring Boot jar, starts the service once and saves the loaded classes (`-XX:ArchiveClassesAtExit`). The real start maps that file into memory.

Measured on a Windows laptop with JDK 21, against a local PostgreSQL. The value is the time that Spring Boot reports, with two runs for each row. Read them as a comparison, not as the numbers on a server.

| Setup | Started in | Memory after 40 requests |
| --- | --- | --- |
| Plain jar, default flags | 4.1 s and 4.5 s | 233 and 252 MB |
| Extracted, with the flags of the image | 2.7 s and 3.3 s | 169 and 170 MB |
| The same, with class data sharing | 1.8 s and 1.9 s | 170 and 168 MB |
| The same, with lazy beans as well | 2.0 s and 1.8 s | 165 and 166 MB |

Lazy beans were dropped. They did not help on top of class data sharing, and a test showed that a service with missing keys would open its port and only fail at the first request.

## Alternatives

- **GraalVM native image** starts much faster, but needs a long and memory-hungry build and extra configuration for reflection.
- **CRaC** restores a running JVM from a snapshot, but needs support from the host and care with open connections and secrets.

## Consequences

- The archive only fits the exact JVM that wrote it, so it is written in the final stage of the image. If it does not fit, the JVM ignores it and starts more slowly.
- `-XX:TieredStopAtLevel=1` keeps the fast compiler only. Starting is quicker and memory use lower, and long-running throughput is lower too. Remove it for a service that stays up under load.
