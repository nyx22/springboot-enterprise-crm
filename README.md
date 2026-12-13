# CRM Web Application

[![CI](https://github.com/nyx22/springboot-enterprise-crm/actions/workflows/ci.yml/badge.svg)](https://github.com/nyx22/springboot-enterprise-crm/actions/workflows/ci.yml)

> **Fork notice:** this repository extends the open-source [wp-ahmed/crm](https://github.com/wp-ahmed/crm) Spring Boot CRM.
> The original application (MVC/Thymeleaf UI, Google integrations, leads/tickets/contracts) is the upstream author's work.
> The extensions listed under [What this fork adds](#what-this-fork-adds) were built by Nishitha Mittapally.

## What this fork adds

| Area | Change |
|------|--------|
| **Stateless JWT REST API** | `POST /api/auth/login` issues HS256 tokens; `GET /api/customers` returns the caller's own customers as a DTO. A dedicated `@Order(0)` security filter chain for `/api/**` is stateless and CSRF-free, and returns JSON `401`/`403` instead of HTML redirects, while browser form login and Google OAuth2 keep working unchanged. |
| **Hardened authentication** | Signing key decoded once at startup, fail-fast on missing/weak keys, real expiry, generic login errors (no username enumeration), suspended accounts rejected on both the API and the browser login (which still redirects to the account-suspended page). |
| **Redis caching** | Dashboard "recent customers" cached in Redis as a typed DTO (no Hibernate entities or polymorphic type metadata in the cache), 10-minute TTL, null values not cached, cache cleared on customer writes using non-blocking `SCAN` instead of `KEYS`. |
| **Docker Compose** | MySQL 8 + Redis 7 + app with health checks; all credentials come from a git-ignored `.env`. |
| **Automated tests + CI** | JUnit 5 / Mockito / MockMvc tests for the JWT service, the JWT filter, account-status handling, the full `/api` security chain and the Redis serializer, plus a full application-context test, run by GitHub Actions on every push and pull request against real MySQL 8 and Redis 7 service containers. |

This CRM (Customer Relationship Management) application is built using Spring Boot MVC, Thymeleaf, Hibernate, MySQL, and Java 17. The application provides a comprehensive solution for managing customer interactions, tasks, appointments, and communication. It also integrates with various Google services, including Google Drive, Gmail, and Google Calendar, to enhance productivity and collaboration.

## **Prerequisites**

Before installing the CRM application, ensure the following:

- Java 17 is installed on your machine.
- MySQL database is set up and running.
- Obtain valid MySQL connection details (URL, username, password).
- Obtain Google API credentials for integration with Google services (Drive, Gmail, Calendar).

## Installation

To install and run the CRM application, follow these steps:

1. Clone the repository from GitHub.
2. Provide the database, Redis and JWT settings as environment variables (they are read by `application.properties`; nothing secret is committed). Redis must be running, because the dashboard cache uses it:

```bash
export DB_URL='jdbc:mysql://localhost:3306/crm?createDatabaseIfNotExist=true'
export SQL_NAME='your_mysql_user'
export SQL_PASSWORD='your_mysql_password'
export REDIS_HOST=localhost            # optional, default localhost
export JWT_SECRET="$(openssl rand -base64 48)"
./mvnw spring-boot:run
```

   Or use [Docker Compose](#running-with-docker-compose) to start MySQL, Redis and the app together.

1. **Set up the necessary Google API credentials for Google integration:**
    - Go to the [Google Cloud Console](https://console.cloud.google.com/).
    - Create a new project or select an existing project.
    - Enable the necessary APIs for your project (e.g., Google Drive, Gmail, Calendar).
    - In the project dashboard, navigate to the **Credentials** section.
    - Click on **Create Credentials** and select **OAuth client ID**.
    - Configure the OAuth consent screen with the required information.
    - Choose the application type as **Web application**.
    - Add the authorized redirect URIs in the **Authorized redirect URIs** section. For example:
        - `http://localhost:8080/login/oauth2/code/google`
        - `http://localhost:8080/employee/settings/handle-granted-access`
        Replace `localhost:8080` with the base URL of your CRM application.
    - Complete the setup and note down the **Client ID** and **Client Secret**.
2. **Modify the Google API scopes for accessing Google services**:
    
    While setting up the Google API credentials, you need to add the required scopes to define the level of access the application has to your Google account. The required scopes depend on the specific features you want to use. Here are the scopes for common Google services:
    
    - Google Drive: `https://www.googleapis.com/auth/drive`
    - Gmail: `https://www.googleapis.com/auth/gmail.readonly`
    - Google Calendar: `https://www.googleapis.com/auth/calendar`
        
        During the setup of your Google credentials, find the section to add the API scopes and include the scopes relevant to the features you intend to use.
        
        [![non-sensitive scopes](https://github.com/wp-ahmed/crm/assets/54330098/f1bc7026-591a-4d40-affa-e038e29591b2)](https://github.com/wp-ahmed/crm/assets/54330098/f1bc7026-591a-4d40-affa-e038e29591b2)

        ![sensitive scopes](https://github.com/wp-ahmed/crm/assets/54330098/14d82922-0904-45d0-9874-da18c90fb352)

        ![restricted scopes](https://github.com/wp-ahmed/crm/assets/54330098/b76a5cf8-c342-42e9-9848-6d0844f83575)

        
3. **Configure the redirect URI for the Google authentication flow:**

```
spring.security.oauth2.client.registration.google.redirect-uri={baseUrl}/login/oauth2/code/{registrationId}

```

1. Customize the authorization and authentication URLs for the application if needed:

```
spring.security.oauth2.client.provider.google.authorization-uri=https://accounts.google.com/o/oauth2/auth
spring.security.oauth2.client.provider.google.token-uri=https://accounts.google.com/o/oauth2/token

```

1. Build the application using Maven:

```bash
mvn clean install

```

1. Run the application:

```bash
mvn spring-boot:run

```

1. Access the CRM application in your web browser at `http://localhost:8080`.

## Features

### User Authentication and Authorization

- Users can log in using their regular credentials or choose to log in using their Google accounts.
- Google login allows users to grant access to Google Drive, Gmail, and Google Calendar.

### Google Drive Integration

- Users can create, delete, and share files and folders with colleagues directly from the CRM application.
- Integration with Google Drive enables seamless collaboration and document management.

### Google Calendar Integration

- Integrated with FullCalendar JS library, users can easily manage their calendar, create, edit, and delete meetings.
- Automated email notifications are sent to attendees when meetings are scheduled or modified.

### Google Gmail Integration

- Users can send emails, save drafts, and manage their inbox, sent items, drafts, and trash directly within the CRM application.
- Gmail integration streamlines communication and enables efficient email management.

### User Roles and Permissions

- The application supports different roles, including Manager, Employee, Sales, and Customers.
- Each role has specific access and permissions tailored to their responsibilities.

### Manager Role

- Managers have access to all features and functionalities in the CRM application.
- They can create new users, assign specific roles to users, define new roles, and manage access to different pages for employees.
- Managers can assign tickets and leads to employees for efficient task allocation.

### Employee Role

- Employees have access to their assigned tickets, leads, contracts, and task history.
- They can manage their customers and create new tickets.
- Employees receive email notifications for newly assigned tasks (configurable in user settings).

### Customer Role

- Customers have access to their tickets, leads, and contracts.
- They receive email notifications for any changes to their tickets, leads, or contracts.
- Customers can manage their notification preferences in their settings.

### Leads Management

- Users can create, update, delete, and view leads.
- Integration with Google Drive allows automatic saving of lead attachments.
- Integration with Google Calendar enables scheduling meetings with customers.

### Tickets Management

- Users can create, update, delete, and view tickets.
- Integration with Google Drive allows automatic saving of ticket attachments.
- Integration with Google Calendar enables scheduling meetings related to tickets.

### Contracts Management

- Users can create, update, delete, and view contracts.
- Contracts can include details such as amount, start and end dates, description, and attachments.
- Integration with Google Drive allows uploading and sharing contracts with customers.

### Email Templates and Campaigns

- Users can create personalized email templates using the Unlayer library's drag-and-drop functionality.
- Email campaigns can be created using the predefined templates.

### User Settings

- Users can configure email settings and Google service access from their settings page.
- Email settings allow employees to enable or disable the automatic sending of emails to customers using predefined email templates when tickets, leads, or other objects are updated.
- Google settings allow users to manage access to Google services, enabling or disabling integration with Google Drive, Gmail, and Google Calendar.

### Screenshots

![login](https://github.com/wp-ahmed/crm/assets/54330098/2cb1fe3f-6e9f-4696-aa03-672893c17af3)
![Ticket details](https://github.com/wp-ahmed/crm/assets/54330098/a7aa060b-7724-4f7e-814d-6f0150d447aa)
![create user](https://github.com/wp-ahmed/crm/assets/54330098/e7b161bb-7555-4a83-9511-3a138ebb61f3)
![show users](https://github.com/wp-ahmed/crm/assets/54330098/3535c32b-560d-4896-a33f-25ad98853c01)
![profile details](https://github.com/wp-ahmed/crm/assets/54330098/bc0e33c7-20b7-4384-8532-5f569740869a)
![Google services](https://github.com/wp-ahmed/crm/assets/54330098/23dd8852-b3e7-40e8-b962-a0b72a14f08e)
![Create google drive folder](https://github.com/wp-ahmed/crm/assets/54330098/b169882a-c48a-49da-859f-fbcbb41430df)
![Create google drive file](https://github.com/wp-ahmed/crm/assets/54330098/94e6e672-3ecf-4ded-91c9-dcfa48a37cd4)
![Listing Drive folder and files](https://github.com/wp-ahmed/crm/assets/54330098/b9832bcf-7b9a-4e82-a137-7ac6ea851b47)
![Compose email](https://github.com/wp-ahmed/crm/assets/54330098/ef4d6d74-1c72-46ce-847a-a8c6df740561)
![Calendar events](https://github.com/wp-ahmed/crm/assets/54330098/7d6b6dde-ba45-4e62-ba9f-f887b287f49d)
![Adding new calendar event](https://github.com/wp-ahmed/crm/assets/54330098/cdaacedb-1bfb-4bf9-8348-afc6424e56c5)
![Adding calendar event](https://github.com/wp-ahmed/crm/assets/54330098/8d88b0cd-717a-4305-a3b9-80bc8747b146)
![inbox emails](https://github.com/wp-ahmed/crm/assets/54330098/c31563e8-956f-4cfb-84fd-b6e8b2003ac9)
![Email notification settings](https://github.com/wp-ahmed/crm/assets/54330098/d2793a76-3c35-4f1d-a4a0-3944b78c409a)
![customer details](https://github.com/wp-ahmed/crm/assets/54330098/964b4af6-1be4-4396-970f-3b4fa96b3843)
![create new ticket](https://github.com/wp-ahmed/crm/assets/54330098/72fa8161-abe2-4cff-b4d1-805d8092f1c4)
![show tickets](https://github.com/wp-ahmed/crm/assets/54330098/694eb71c-a20b-45aa-b2e5-04f08f459ad0)
![create email templates](https://github.com/wp-ahmed/crm/assets/54330098/90e9093e-81aa-41c3-a9a6-0956df3b3716)
![contract details](https://github.com/wp-ahmed/crm/assets/54330098/b5819c49-e8fa-4a81-9e42-df81fdba2cec)



## Contributing

Contributions to the CRM Web Application are welcome! If you spot any bugs or would like to propose new features, please open an issue or submit a pull request.

## License

This project is licensed under the MIT License.

## Running with Docker Compose

1. Copy `.env.example` to `.env` and replace every placeholder. Generate the JWT key with `openssl rand -base64 48`. Never commit `.env`.
2. Build the WAR (the Dockerfile copies `target/crm.war`), then start the stack:

```bash
./mvnw -B clean package -DskipTests
docker compose up -d --build
```

The app is served at `http://localhost:8081`; MySQL is exposed on host port `3307` and Redis on `6379`.

| Variable | Required | Purpose |
|----------|----------|---------|
| `MYSQL_ROOT_PASSWORD`, `MYSQL_DATABASE`, `MYSQL_USER`, `MYSQL_PASSWORD` | yes | Database container and app connection |
| `JWT_SECRET` | yes | Base64-encoded HMAC key, at least 32 bytes after decoding |
| `JWT_EXPIRATION` | no | Token lifetime in milliseconds (default `3600000`) |

## REST API

```bash
# 1. Exchange employee/manager credentials for a token
curl -s -X POST http://localhost:8081/api/auth/login \
     -H 'Content-Type: application/json' \
     -d '{"username":"alice","password":"..."}'
# => {"token":"eyJ...","expiresIn":3600000}

# 2. Call the API with the bearer token
curl -s http://localhost:8081/api/customers -H "Authorization: Bearer eyJ..."
```

| Situation | Response |
|-----------|----------|
| Missing token | `401` JSON, `WWW-Authenticate: Bearer` |
| Malformed, tampered, expired or foreign-key token; unknown or suspended user | `401` JSON |
| Valid token but customer-portal role | `403` JSON |
| Wrong credentials, unknown or suspended user at login | `401` with the same generic message |
| Blank fields or invalid JSON at login | `400` JSON |

## Tests and CI

Every push and pull request runs `./mvnw verify` in [GitHub Actions](.github/workflows/ci.yml) against MySQL 8 and Redis 7 service containers. Most tests are plain unit or MockMvc slice tests and need no database; `CrmApplicationTests` boots the full application against the CI services. `RecentCustomersCacheBenchmarkTest` also uses them to time the recent-customers lookup with and without Redis; in CI a cache hit was 85-91% faster than querying MySQL (see [docs/CHANGES.md](docs/CHANGES.md#benchmark)).

See [docs/CHANGES.md](docs/CHANGES.md) for the design notes behind these changes.
