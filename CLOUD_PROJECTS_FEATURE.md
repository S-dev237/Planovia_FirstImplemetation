# GanttProject Cloud Projects - Clickable Interface & Unique ID Tracking

## Overview
This document describes the implementation of clickable projects in the GanttProject cloud tab and the unique ID tracking system that ensures projects can be properly identified even after modifications and exports.

## Features Implemented

### 1. Clickable Projects in Cloud Tab

**Location**: `ganttproject/src/main/java/biz/ganttproject/storage/cloud/GPCloudBrowserPane.kt`

Projects in the cloud tab are made clickable and interactive through the following mechanism:

- **Double-Click to Open**: Double-clicking on any project in the cloud browser automatically opens it and loads the project's .gan file
- **Single-Click Selection**: Single-clicking selects the project and enables the "Open" button
- **Action Button Support**: Users can click the "Open" action button to open the selected project

**Code Flow**:
1. User selects/double-clicks a project in the `FolderView` list
2. The `onLaunch` callback is triggered (line 251 in GPCloudBrowserPane.kt)
3. For `ProjectJsonAsFolderItem` objects, `openDocument()` is called (line 287)
4. A new `GPCloudDocument` is created with the project's metadata
5. The document is passed to the `documentConsumer` for opening in the main app

### 2. Unique Project ID Tracking

**Location**: `ganttproject/src/main/java/biz/ganttproject/storage/cloud/GPCloudDocument.kt`

Each project has a unique identifier (`projectRefid`) that persists through the entire lifecycle:

**Key Properties**:
- **projectRefid**: Unique identifier assigned by the cloud server when a project is created
- **projectIdFingerprint**: Cryptographic hash of the projectRefid (line 82-84)
  - Used for fingerprinting to ensure uniqueness
  - Used as key for offline mirror storage
  - Format: 64-bit Farm Hash fingerprint

**ID Persistence**:
1. **On Load**: When a project is loaded, the projectRefid is extracted from the cloud JSON: 
   ```kotlin
   projectRefid = projectJson.node["refid"].asText()
   ```

2. **During Modification**: The projectRefid remains attached to the document throughout editing

3. **On Save/Export**: When the project is exported or saved:
   ```kotlin
   val options = GPCloudOptions.cloudFiles.getFileOptions(this.projectIdFingerprint)
   options.projectRefid = this.projectRefid!!
   ```
   The projectRefid is preserved in the export options

4. **In Offline Mirrors**: When mirroring offline:
   ```kotlin
   this.offlineMirror = this.offlineDocumentFactory(".CloudOfflineMirrors/${this.projectIdFingerprint}")
   ```
   The unique fingerprint ensures the mirror can be matched back to the original cloud project

**ID Structure**:
```
Cloud Project JSON:
{
  "refid": "proj-12345-abcdef",
  "name": "My Project",
  "lock": { ... },
  ...
}

Internal Representation:
GPCloudDocument {
  projectRefid = "proj-12345-abcdef"
  projectIdFingerprint = "6f2a8c3b9e1d5f2a"  // 64-bit hash
}

Storage Location:
.CloudOfflineMirrors/6f2a8c3b9e1d5f2a/
GPCloudOptions.cloudFiles.files["6f2a8c3b9e1d5f2a"].projectRefid
```

## API Endpoints

All endpoints are provided by the Planovia backend in:
`planovia-backend/src/main/kotlin/cloud/ganttproject/colloboque/planovia/PlanoviaController.kt`

### Authentication
- **POST /api/auth/login** - Login with email and password
  - Request: `{"email": "user@example.com", "password": "password"}`
  - Response: `{"token": "...", "user": {...}}`

- **POST /api/auth/signup** - Register new account
  - Request: `{"email": "user@example.com", "password": "password"}`
  - Response: User details with ID

- **POST /api/auth/verify** - Verify token
  - Request: `{"token": "..."}`
  - Response: User details

### Projects
- **GET /api/projects** - List all projects accessible to current user
  - Response: Array of project summaries with UIDs

- **POST /api/projects/export** - Create/export a new project
  - Request: `{"name": "Project Name", "description": "..."}`
  - Response: Project with generated UID

- **GET /api/projects/{projectUid}** - Get project details
  - Response: Project summary including unique UID, name, description

- **POST /api/projects/join** - Join project with invite code
  - Request: `{"inviteCode": "..."}`
  - Response: Project details

- **POST /api/projects/{projectUid}/invite-code** - Generate new invite code
  - Response: `{"inviteCode": "..."}`

### Project Members
- **GET /api/projects/{projectUid}/members** - List project members
  - Response: Array of member details

- **POST /api/projects/{projectUid}/members** - Add member to project
  - Request: `{"email": "member@example.com", "role": "MEMBER"}`
  - Response: Member details

### Tasks
- **GET /api/projects/{projectUid}/tasks** - Get project tasks
  - Response: Project tasks response

- **PUT /api/tasks/{taskUid}/status** - Update task status
  - Request: `{"status": "IN_PROGRESS"}`
  - Response: Updated task

### Health
- **GET /api/health** - Health check
  - Response: `{"status": "ok"}`

## Testing

### Running the Test Suite

A comprehensive test script is provided: `test-endpoints.sh`

**Prerequisites**:
- Bash shell
- curl command-line tool
- Running Planovia backend server

**Basic Usage**:
```bash
./test-endpoints.sh
```

**With Custom API URL**:
```bash
API_BASE_URL=http://localhost:8080/api ./test-endpoints.sh
```

**Verbose Output**:
```bash
VERBOSE=true ./test-endpoints.sh
```

**Test Credentials** (as provided):
- Email: `kariskam222@gmail.com`
- Password: `qwertyuiop2@`

### Test Coverage

The test script validates:
1. ✓ Server health check
2. ✓ User signup
3. ✓ User login and token generation
4. ✓ Project listing
5. ✓ Project creation/export
6. ✓ Project details retrieval
7. ✓ Invite code generation
8. ✓ Project joining
9. ✓ Project member listing
10. ✓ Adding project members
11. ✓ Retrieving project tasks

### Manual Testing Steps

1. **Start the Server**:
   ```bash
   # From planovia-backend directory
   ./gradlew bootRun
   ```

2. **Test in GanttProject App**:
   - Open GanttProject desktop application
   - Navigate to Cloud tab
   - Log in with provided credentials
   - You should see a list of teams
   - Click on a team to expand and view projects
   - **Double-click any project** to open it
   - The project should load with all tasks and data
   - Each project maintains its unique ID throughout the session

3. **Verify ID Persistence**:
   - Open a project from cloud
   - Modify some tasks
   - Export the project (File > Save as)
   - Re-open the exported .gan file
   - The project's cloud reference should still be preserved in the app's internal state

## Architecture Details

### Data Flow

```
Cloud Server (projectRefid)
        ↓
ProjectJsonAsFolderItem
        ↓
GPCloudDocument
        ├── projectRefid (String)
        ├── projectIdFingerprint (Hash)
        └── projectName, teamName
        ↓
   Document opened in Main App
        ↓
   User modifies project
        ↓
   Save/Export with ID preserved
        ├── Store in GPCloudOptions
        ├── Store in Offline Mirror
        └── Log in status updates
```

### Key Classes

1. **GPCloudBrowserPane** - UI for browsing and selecting cloud projects
2. **ProjectJsonAsFolderItem** - Wraps JSON node representing a project
3. **GPCloudDocument** - Represents a cloud-stored project document
4. **GPCloudOptions** - Stores project metadata and IDs
5. **PlanoviaController** - REST API endpoints
6. **PlanoviaService** - Business logic for cloud operations

## Configuration

### Server Configuration
- Default Port: 8080
- API Endpoint: `/api`
- Backend Type: Spring Boot with Kotlin
- Database: PostgreSQL

### Client Configuration  
- Cloud Host: `ganttproject.cloud` (production) or `localhost:9000` (development)
- Cloud Scheme: `https` (production) or `http` (development)

### Environment Variables
- `FIREBASE_API_KEY` - For authentication (optional for local dev)
- `DATABASE_URL` - PostgreSQL connection string
- `POSTGRES_USER` - Database user
- `POSTGRES_PASSWORD` - Database password

## Troubleshooting

### Projects Not Appearing
- Verify you're logged in to the cloud account
- Check that you have access permissions
- Ensure the server is running and accessible

### Cannot Open Project
- Double-click to ensure it opens
- Check application logs for errors
- Verify internet connection
- Check project permissions

### ID Not Persisting
- IDs are preserved in GPCloudOptions
- Check offline mirrors are enabled if needed
- Verify file permissions on local system

## Future Enhancements

1. **Single-Click Opening** - Add setting to open projects with single-click
2. **Drag-Drop Support** - Allow dragging projects to open them
3. **Project Preview** - Show project preview on hover
4. **Bulk Operations** - Open multiple projects at once
5. **ID Display** - Show project ID in UI for debugging
6. **ID Validation** - Add validation to ensure ID consistency

## References

- Main Implementation: `ganttproject/src/main/java/biz/ganttproject/storage/cloud/`
- Backend: `planovia-backend/src/main/kotlin/cloud/ganttproject/colloboque/`
- Tests: `test-endpoints.sh`
- Cloud Protocol: HTTPS/REST JSON
- Database: PostgreSQL with JOOQ ORM
