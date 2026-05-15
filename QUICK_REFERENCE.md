# Quick Reference - Cloud Projects Testing

## Start Backend Server

```bash
cd /home/karis/Documents/GitHub/ganttproject/planovia-backend
./gradlew bootRun
```

Server will be available at: **http://localhost:8080/api**

## Test Credentials

```
Email:    kariskam222@gmail.com
Password: qwertyuiop2@
```

## Running Tests

### Python (Recommended)
```bash
cd /home/karis/Documents/GitHub/ganttproject
./test-endpoints.py                    # Basic run
./test-endpoints.py --verbose          # With details
./test-endpoints.py --help             # Show options
```

### Bash
```bash
cd /home/karis/Documents/GitHub/ganttproject
./test-endpoints.sh                    # Basic run
VERBOSE=true ./test-endpoints.sh       # With details
```

### Manual (curl)
```bash
# Test health
curl http://localhost:8080/api/health

# Login (get token)
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"kariskam222@gmail.com","password":"qwertyuiop2@"}' \
  | grep -o '"token":"[^"]*"' | cut -d'"' -f4)

echo "Token: $TOKEN"

# List projects (requires token)
curl -H "Authorization: Bearer $TOKEN" \
  http://localhost:8080/api/projects
```

## Testing in Desktop App

1. Open GanttProject application
2. Go to: **File → Open from Cloud**
3. Login with provided credentials
4. Browse to a team and see projects
5. **Double-click any project** to open it
6. Project loads with all data
7. Modify and save
8. **Unique ID preserved internally** (verify in cloud sync)

## Files Available

| File | Purpose | Language |
|------|---------|----------|
| `test-endpoints.py` | API test client | Python 3.6+ |
| `test-endpoints.sh` | API test suite | Bash |
| `CLOUD_PROJECTS_FEATURE.md` | Feature documentation | Markdown |
| `TESTING_GUIDE.md` | Testing instructions | Markdown |
| `README_CLOUD_PROJECTS.md` | Complete summary | Markdown |

## What Gets Tested (11 Tests)

```
✓ Health Check          - Verify server is responding
✓ Signup               - Create new user account
✓ Login                - Authenticate and get token
✓ List Projects        - Fetch user's projects
✓ Create Project       - Export new project with unique UID
✓ Get Project          - Retrieve project details
✓ Generate Invite      - Create invite code for sharing
✓ Join Project         - Join using invite code
✓ List Members         - Show project members
✓ Add Member           - Add user to project
✓ Get Tasks            - Retrieve project tasks
```

## Expected Output - Python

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

[... 10 more tests ...]

============================================================
TEST SUMMARY
============================================================

Total Tests:  11
Passed:       11
Failed:       0

✓ All tests passed!
```

## Expected Output - Bash

```
[22:30:45] ✓ SUCCESS: Server is healthy
[22:30:46] ✓ SUCCESS: Signup successful. User ID: user-123456
[22:30:47] ✓ SUCCESS: Login successful. Token: eyJhbGc...
[22:30:48] ✓ SUCCESS: Retrieved 5 projects
[22:30:49] ✓ SUCCESS: Project created with UID: proj-abc123
[22:30:50] ✓ SUCCESS: Retrieved project details
[22:30:51] ✓ SUCCESS: Invite code generated: ABC12345
[22:30:52] ✓ SUCCESS: Successfully joined project
[22:30:53] ✓ SUCCESS: Retrieved 2 project members
[22:30:54] ✓ SUCCESS: Member added successfully
[22:30:55] ✓ SUCCESS: Retrieved 15 tasks

═══════════════════════════════════════════════════════
Test Summary
═══════════════════════════════════════════════════════

Total Tests: 11
Passed: ✓ 11
Failed: ✗ 0

✓ All tests passed!
```

## Troubleshooting Quick Fixes

| Problem | Solution |
|---------|----------|
| Connection refused | Run `./gradlew bootRun` in planovia-backend |
| 401 Unauthorized | Check email/password match credentials |
| 404 Project not found | Create project first with export endpoint |
| Curl command not found | Install curl: `apt install curl` or `brew install curl` |
| Python not found | Install Python 3: `apt install python3` or `brew install python3` |
| Module requests not found | Install: `pip3 install requests` |

## Verify Installation

```bash
# Check prerequisites
curl --version              # Should show version
python3 --version          # Should show Python 3.6+
bash --version             # Should show Bash 4.0+

# Check server
curl http://localhost:8080/api/health  # Should return {"status":"ok"}

# Check test files
ls -la test-endpoints.*   # Should show both .sh and .py files
chmod +x test-endpoints.* # Make sure they're executable
```

## Verify Unique ID Tracking

1. **Create a project**:
   ```bash
   ./test-endpoints.py --verbose 2>&1 | grep "Project UID"
   ```
   Note the UID

2. **In GanttProject app**:
   - Open the created project from Cloud tab
   - Note internal project ID in app logs

3. **Modify and save**:
   - Add/edit tasks
   - Save the project

4. **Verify ID preserved**:
   - Check GPCloudOptions storage
   - Re-open project and verify it syncs with same ID

## More Information

See complete documentation:
- `CLOUD_PROJECTS_FEATURE.md` - Full feature documentation
- `TESTING_GUIDE.md` - Detailed testing guide
- `README_CLOUD_PROJECTS.md` - Implementation summary

## API Endpoint Reference

| Endpoint | Method | Purpose |
|----------|--------|---------|
| `/api/health` | GET | Server health |
| `/api/auth/login` | POST | User login |
| `/api/auth/signup` | POST | User signup |
| `/api/projects` | GET | List projects |
| `/api/projects/export` | POST | Create project |
| `/api/projects/{uid}` | GET | Get project |
| `/api/projects/join` | POST | Join project |
| `/api/projects/{uid}/invite-code` | POST | Generate invite |
| `/api/projects/{uid}/members` | GET/POST | Manage members |
| `/api/projects/{uid}/tasks` | GET | Get tasks |

---

**Status**: ✅ Ready for Testing  
**Test Credentials**: kariskam222@gmail.com / qwertyuiop2@  
**Backend Port**: 8080  
**API Base**: http://localhost:8080/api
