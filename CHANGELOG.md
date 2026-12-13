# Changelog

All notable changes to this project will be documented in this file.

## [Unreleased]

### Fixed

#### Google OAuth and Account Linking
- Fixed Google OAuth login and callback handling.
- Improved handling of existing CRM users and OAuth account linking.
- Reused existing OAuth user records where possible to avoid duplicate records.
- Added validation for OAuth state, authentication, and callback parameters.
- Preserved existing refresh tokens when Google does not return a new refresh token.
- Improved access-token expiration and granted-scope handling.
- Improved handling of missing or revoked authorization tokens.
- Added safer handling of missing OAuth users and authentication details.
- Improved role resolution and post-login redirects.

#### Gmail Integration
- Removed unsupported Gmail API query parameters.
- Updated Inbox retrieval to use the INBOX label.
- Improved retrieval across Gmail folders and labels.
- Optimized email count retrieval using Gmail's result size estimate.
- Improved handling and logging of Gmail retrieval errors.
- Corrected Thymeleaf fragment references in Gmail templates.

#### Google Calendar Integration
- Fixed event date and timezone formatting.
- Added support for all-day calendar events.
- Improved handling of missing event dates and empty event responses.
- Improved event title and date-time handling.
- Trimmed attendee email addresses and ignored blank entries during event creation.

#### Authentication and Dashboard
- Improved authenticated-user and CRM account resolution.
- Added safer handling of missing customer and user records.
- Improved dashboard resilience when calendar data is unavailable.

### Changed

#### Database
- Changed OAuth access-token and refresh-token columns to TEXT.
- Allowed refresh-token fields to be NULL when Google does not provide a refresh token.
- Updated the SQL schema to reflect the OAuth token storage changes.

#### Configuration and Deployment
- Moved Google OAuth client credentials to environment variables.
- Updated Docker Compose to pass Google OAuth credentials to the application.
- Updated the application base URL to match the configured local application port.
- Introduced a multi-stage Docker build using Maven and a Java 17 runtime image.
- Updated `.dockerignore` to exclude build artifacts and unnecessary local files.

### Verification Notes

- Manually verified Google OAuth login and the relevant account flows.
- Manually verified Gmail folder and email-list loading.
- Manually verified the Google Calendar event date/time issue was resolved.
- Verified customer registration and login flows during local testing.
- The Docker build uses `-DskipTests`; this changelog does not claim that the automated test suite passed.
