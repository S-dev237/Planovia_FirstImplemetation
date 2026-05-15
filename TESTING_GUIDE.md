# Testing GanttProject Cloud API Endpoints

This document provides comprehensive instructions for testing all GanttProject Cloud API endpoints.

## Overview

Two test suites are provided for testing the Planovia backend API:

1. **Bash Test Script** (`test-endpoints.sh`) - Lightweight, minimal dependencies
2. **Python Test Client** (`test-endpoints.py`) - Rich features, better output, more control

## Test Credentials

All tests use the following credentials:
- **Email**: `kariskam222@gmail.com`
- **Password**: `qwertyuiop2@`

## Prerequisites

### For Bash Script
- Bash shell (version 4.0+)
- `curl` command-line tool
- Running Planovia backend server

### For Python Script
- Python 3.6+
- `requests` library (`pip install requests`)
- Running Planovia backend server

## Starting the Backend Server

### Using Gradle (Recommended)

```bash
cd /home/karis/Documents/GitHub/ganttproject/planovia-backend
./gradlew bootRun
```

The server will start on:
- HTTP Port: `8080`
- API Endpoint: `http://localhost:8080/api`

### Using Docker (if available)

```bash
docker run -p 8080:8080 ganttproject-cloud:latest
```

### Verify Server is Running

```bash
curl http://localhost:8080/api/health
# Expected response: {"status":"ok"}
```

## Running Tests

### Option 1: Python Test Client (Recommended)

#### Basic Usage
```bash
cd /home/karis/Documents/GitHub/ganttproject
./test-endpoints.py
```

#### With Custom API URL
```bash
./test-endpoints.py --url http://your-server:8080/api
```

#### Verbose Output
```bash
./test-endpoints.py --verbose
```

#### Custom Credentials
```bash
./test-endpoints.py --email your@email.com --password yourpass
```

#### Full Example with All Options
```bash
./test-endpoints.py \
  --url http://localhost:8080/api \
  --email kariskam222@gmail.com \
  --password qwertyuiop2@ \
  --verbose
```

### Option 2: Bash Test Script

#### Basic Usage
```bash
cd /home/karis/Documents/GitHub/ganttproject
./test-endpoints.sh
```

#### With Custom API URL
```bash
API_BASE_URL=http://your-server:8080/api ./test-endpoints.sh
```

#### Verbose Output
```bash
VERBOSE=true ./test-endpoints.sh
```

### Option 3: Manual curl Testing

Test individual endpoints manually:

#### Health Check
```bash
curl -X GET http://localhost:8080/api/health
```

#### Login
```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{
    "email": "kariskam222@gmail.com",
    "password": "qwertyuiop2@"
  }'
```

#### List Projects (requires auth token)
```bash
curl -X GET http://localhost:8080/api/projects \
  -H 'Authorization: Bearer <YOUR_TOKEN_HERE>'
```

#### Create Project
```bash
curl -X POST http://localhost:8080/api/projects/export \
  -H 'Content-Type: application/json' \
  -H 'Authorization: Bearer <YOUR_TOKEN_HERE>' \
  -d '{
    "name": "My Test Project",
    "description": "A test project for API testing"
  }'
```

## Expected Test Results

### Test Sequence

| # | Test | Expected Result |
|---|------|-----------------|
| 1 | Health Check | ✓ Server responds with status: ok |
| 2 | User Signup | ✓ New user created with unique ID |
| 3 | User Login | ✓ Authentication token generated |
| 4 | List Projects | ✓ Returns array of projects (may be empty) |
| 5 | Create Project | ✓ New project created with unique UID |
| 6 | Get Project | ✓ Project details retrieved |
| 7 | Generate Invite | ✓ Invite code created for project |
| 8 | Join Project | ✓ User joins project with invite code |
| 9 | List Members | ✓ Project members listed |
| 10 | Add Member | ✓ New member added to project |
| 11 | Get Tasks | ✓ Project tasks retrieved |

### Sample Python Output

```
╔═══════════════════════════════════════════════════════╗
║     GanttProject Cloud API Test Suite v1.0           ║
╚═══════════════════════════════════════════════════════╝

ℹ API Base URL: http://localhost:8080/api
ℹ Test Email: kariskam222@gmail.com
ℹ Timestamp: 2026-05-14 22:30:45.123456

============================================================
TEST 1: Health Check
============================================================

✓ Health Check - Server is healthy

============================================================
TEST 2: User Signup
============================================================

✓ Signup - User ID: user-123456789

[... more tests ...]

============================================================
TEST SUMMARY
============================================================

Total Tests:  11
Passed:       11
Failed:       0

✓ All tests passed!
```

## Troubleshooting

### Connection Refused
**Problem**: `Failed to connect to localhost:8080`
**Solution**: Ensure the server is running with `./gradlew bootRun`

### Authentication Failed
**Problem**: `HTTP 401 Unauthorized`
**Solution**: 
- Verify credentials are correct
- Check that server is running
- Ensure token is properly passed in Authorization header

### Project Not Found (404)
**Problem**: `GET /projects/{uid}` returns 404
**Solution**:
- Verify the project UID is correct
- Ensure you have permissions to access the project
- Try creating a new project first

### Database Connection Error
**Problem**: Server starts but returns database errors
**Solution**:
- Ensure PostgreSQL is running (if using local database)
- Check database connection string
- Verify database credentials
- For local dev, database may not be required (mock mode)

### "Network is unreachable"
**Problem**: curl/script fails with network error
**Solution**:
- Verify server is listening: `netstat -tulpn | grep 8080`
- Try localhost vs 127.0.0.1
- Check firewall rules
- Verify API_BASE_URL environment variable is set correctly

## Advanced Testing

### Load Testing
```bash
# Test with 100 concurrent requests (requires Apache Bench)
ab -n 100 -c 10 http://localhost:8080/api/health
```

### Testing with Different Email Addresses
```bash
# Create test with unique email each time
for i in {1..5}; do
  ./test-endpoints.py \
    --email "test$i@example.com" \
    --password "password$i"
done
```

### Continuous Testing
```bash
# Run tests every 30 seconds
while true; do
  ./test-endpoints.py
  echo "Sleeping for 30 seconds..."
  sleep 30
done
```

### Debugging Request/Response
```bash
# Enable verbose mode to see all requests and responses
VERBOSE=true ./test-endpoints.sh 2>&1 | tee test-results.log

# Or with Python
./test-endpoints.py --verbose 2>&1 | tee test-results.log
```

## Test Coverage Details

### Authentication Tests
- [x] Signup with email and password
- [x] Login and token generation
- [x] Token verification
- [x] Authorization headers

### Project Management Tests
- [x] List user's projects
- [x] Create/export new project
- [x] Get project details
- [x] Join project with invite code
- [x] Regenerate invite code

### Team/Member Tests
- [x] List project members
- [x] Add member to project
- [x] Member roles (MEMBER, OWNER)

### Task Tests
- [x] Retrieve project tasks
- [x] Update task status
- [x] Task assignment

## Unique ID Tracking Tests

To verify unique project IDs are working:

1. **Export a project** via API or UI
2. **Note the project UID** from the response
3. **Modify the project** (add/edit tasks)
4. **Save/export** the project
5. **Verify in logs** that the UID is preserved
6. **Check cloud storage** that the project is linked to same UID

### Manual Verification Steps

```bash
# 1. Create a project and note its UID
PROJECT_UID=$(curl -s -X POST http://localhost:8080/api/projects/export \
  -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"name":"Test"}' | grep -o '"uid":"[^"]*"' | cut -d'"' -f4)

echo "Created project: $PROJECT_UID"

# 2. Verify the UID persists
curl -s -X GET http://localhost:8080/api/projects/$PROJECT_UID \
  -H "Authorization: Bearer $TOKEN" | grep "uid"

# 3. Add a member to confirm access
curl -s -X POST http://localhost:8080/api/projects/$PROJECT_UID/members \
  -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"email":"test@example.com","role":"MEMBER"}'
```

## Performance Benchmarks

Expected response times (from localhost):
- Health Check: < 10ms
- Login: 50-200ms
- List Projects: 100-500ms (depends on number of projects)
- Get Project: 100-300ms
- Add Member: 50-200ms

## Integration with GanttProject Desktop App

To test the full integration:

1. **Start the backend server**
2. **Open GanttProject desktop app**
3. **Go to Cloud tab**
4. **Log in** with test credentials
5. **Browse teams and projects**
6. **Double-click a project** to open it
7. **Modify and save** the project
8. **Verify the unique ID** is preserved in app logs

## CI/CD Integration

### GitHub Actions Example
```yaml
name: API Tests
on: [push, pull_request]
jobs:
  test:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v2
      - name: Start server
        run: cd planovia-backend && ./gradlew bootRun &
      - name: Wait for server
        run: sleep 10
      - name: Run tests
        run: ./test-endpoints.py --verbose
```

### Jenkins Pipeline Example
```groovy
pipeline {
  stages {
    stage('Start Server') {
      steps {
        sh 'cd planovia-backend && ./gradlew bootRun &'
        sleep 10
      }
    }
    stage('Test APIs') {
      steps {
        sh './test-endpoints.py'
      }
    }
  }
}
```

## Reporting Issues

If tests fail, please provide:

1. **Test output** (with `--verbose` flag)
2. **Server logs** (from `./gradlew bootRun`)
3. **Environment info**:
   ```bash
   echo "API URL: $API_BASE_URL"
   uname -a
   python3 --version
   curl --version
   ```
4. **Exact error messages**

## Further Reading

- [Cloud Features Documentation](./CLOUD_PROJECTS_FEATURE.md)
- [API Reference](./planovia-backend/README.md)
- [Architecture Documentation](./docs/)

---

**Last Updated**: May 14, 2026  
**Test Suite Version**: 1.0
