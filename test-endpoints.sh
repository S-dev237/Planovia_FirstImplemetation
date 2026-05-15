#!/bin/bash

# GanttProject Cloud API Endpoint Test Script
# Tests all Planovia endpoints with the provided credentials

set -e

# Configuration
API_BASE_URL="${API_BASE_URL:-http://localhost:8080/api}"
EMAIL="kariskam222@gmail.com"
PASSWORD="qwertyuiop2@"
VERBOSE="${VERBOSE:-false}"

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

# Global variables
AUTH_TOKEN=""
CURRENT_USER=""
CURRENT_PROJECT_UID=""
INVITE_CODE=""

# Helper function to print colored output
print_status() {
    local status=$1
    local message=$2
    case $status in
        "SUCCESS")
            echo -e "${GREEN}✓ SUCCESS:${NC} $message"
            ;;
        "FAIL")
            echo -e "${RED}✗ FAIL:${NC} $message"
            ;;
        "INFO")
            echo -e "${BLUE}ℹ INFO:${NC} $message"
            ;;
        "SECTION")
            echo -e "\n${YELLOW}═══════════════════════════════════${NC}"
            echo -e "${YELLOW}$message${NC}"
            echo -e "${YELLOW}═══════════════════════════════════${NC}\n"
            ;;
    esac
}

# Helper function to make API calls
api_call() {
    local method=$1
    local endpoint=$2
    local data=$3
    local expected_code=${4:-200}
    
    local url="$API_BASE_URL$endpoint"
    local headers="-H 'Content-Type: application/json'"
    
    if [ -n "$AUTH_TOKEN" ]; then
        headers="$headers -H 'Authorization: Bearer $AUTH_TOKEN'"
    fi
    
    if [ "$VERBOSE" = "true" ]; then
        print_status "INFO" "Making $method request to $url"
        if [ -n "$data" ]; then
            print_status "INFO" "Request body: $data"
        fi
    fi
    
    local response
    if [ -n "$data" ]; then
        response=$(curl -s -w "\n%{http_code}" -X $method \
            -H 'Content-Type: application/json' \
            ${AUTH_TOKEN:+-H "Authorization: Bearer $AUTH_TOKEN"} \
            -d "$data" \
            "$url")
    else
        response=$(curl -s -w "\n%{http_code}" -X $method \
            ${AUTH_TOKEN:+-H "Authorization: Bearer $AUTH_TOKEN"} \
            "$url")
    fi
    
    local http_code=$(echo "$response" | tail -n1)
    local body=$(echo "$response" | sed '$d')
    
    if [ "$http_code" = "$expected_code" ]; then
        print_status "SUCCESS" "$method $endpoint returned $http_code"
        echo "$body"
        return 0
    else
        print_status "FAIL" "$method $endpoint returned $http_code (expected $expected_code)"
        echo "Response body: $body"
        return 1
    fi
}

# Test Health Check
test_health() {
    print_status "SECTION" "TEST 1: Health Check"
    
    local response=$(api_call "GET" "/health" "" "200")
    if echo "$response" | grep -q "ok"; then
        print_status "SUCCESS" "Server is healthy"
        return 0
    else
        print_status "FAIL" "Health check failed"
        return 1
    fi
}

# Test Signup
test_signup() {
    print_status "SECTION" "TEST 2: User Signup"
    
    local signup_data="{\"email\": \"$EMAIL\", \"password\": \"$PASSWORD\"}"
    local response=$(api_call "POST" "/auth/signup" "$signup_data" "200")
    
    if echo "$response" | grep -q "\"id\""; then
        CURRENT_USER=$(echo "$response" | grep -o '"id":"[^"]*"' | cut -d'"' -f4)
        print_status "SUCCESS" "Signup successful. User ID: $CURRENT_USER"
        return 0
    else
        print_status "FAIL" "Signup failed"
        return 1
    fi
}

# Test Login
test_login() {
    print_status "SECTION" "TEST 3: User Login"
    
    local login_data="{\"email\": \"$EMAIL\", \"password\": \"$PASSWORD\"}"
    local response=$(api_call "POST" "/auth/login" "$login_data" "200")
    
    if echo "$response" | grep -q "\"token\""; then
        AUTH_TOKEN=$(echo "$response" | grep -o '"token":"[^"]*"' | cut -d'"' -f4)
        CURRENT_USER=$(echo "$response" | grep -o '"id":"[^"]*"' | head -1 | cut -d'"' -f4)
        print_status "SUCCESS" "Login successful. Token: ${AUTH_TOKEN:0:20}..."
        return 0
    else
        print_status "FAIL" "Login failed"
        return 1
    fi
}

# Test List Projects
test_list_projects() {
    print_status "SECTION" "TEST 4: List Projects"
    
    local response=$(api_call "GET" "/projects" "" "200")
    
    if [ -n "$response" ]; then
        local count=$(echo "$response" | grep -o '"uid":"[^"]*"' | wc -l)
        print_status "SUCCESS" "Retrieved $count projects"
        
        # Extract first project UID if available
        CURRENT_PROJECT_UID=$(echo "$response" | grep -o '"uid":"[^"]*"' | head -1 | cut -d'"' -f4)
        if [ -n "$CURRENT_PROJECT_UID" ]; then
            print_status "INFO" "First project UID: $CURRENT_PROJECT_UID"
        fi
        return 0
    else
        print_status "FAIL" "Failed to list projects"
        return 1
    fi
}

# Test Create Project (Export)
test_export_project() {
    print_status "SECTION" "TEST 5: Create/Export Project"
    
    local export_data="{\"name\": \"Test Project $(date +%s)\", \"description\": \"Test project created at $(date)\"}"
    local response=$(api_call "POST" "/projects/export" "$export_data" "200")
    
    if echo "$response" | grep -q "\"uid\""; then
        CURRENT_PROJECT_UID=$(echo "$response" | grep -o '"uid":"[^"]*"' | cut -d'"' -f4)
        print_status "SUCCESS" "Project created with UID: $CURRENT_PROJECT_UID"
        return 0
    else
        print_status "FAIL" "Failed to create project"
        return 1
    fi
}

# Test Get Project Details
test_get_project() {
    print_status "SECTION" "TEST 6: Get Project Details"
    
    if [ -z "$CURRENT_PROJECT_UID" ]; then
        print_status "FAIL" "No project UID available. Run export test first."
        return 1
    fi
    
    local response=$(api_call "GET" "/projects/$CURRENT_PROJECT_UID" "" "200")
    
    if echo "$response" | grep -q "\"uid\""; then
        print_status "SUCCESS" "Retrieved project details"
        echo "$response" | grep -o '"name":"[^"]*"'
        return 0
    else
        print_status "FAIL" "Failed to get project details"
        return 1
    fi
}

# Test Generate Invite Code
test_regenerate_invite_code() {
    print_status "SECTION" "TEST 7: Regenerate Invite Code"
    
    if [ -z "$CURRENT_PROJECT_UID" ]; then
        print_status "FAIL" "No project UID available. Run export test first."
        return 1
    fi
    
    local response=$(api_call "POST" "/projects/$CURRENT_PROJECT_UID/invite-code" "" "200")
    
    if echo "$response" | grep -q "\"inviteCode\""; then
        INVITE_CODE=$(echo "$response" | grep -o '"inviteCode":"[^"]*"' | cut -d'"' -f4)
        print_status "SUCCESS" "Invite code generated: $INVITE_CODE"
        return 0
    else
        print_status "FAIL" "Failed to generate invite code"
        return 1
    fi
}

# Test Join Project
test_join_project() {
    print_status "SECTION" "TEST 8: Join Project with Invite Code"
    
    if [ -z "$INVITE_CODE" ]; then
        print_status "INFO" "Skipping join test - no invite code available"
        return 0
    fi
    
    local join_data="{\"inviteCode\": \"$INVITE_CODE\"}"
    local response=$(api_call "POST" "/projects/join" "$join_data" "200")
    
    if echo "$response" | grep -q "\"uid\""; then
        print_status "SUCCESS" "Successfully joined project"
        return 0
    else
        print_status "FAIL" "Failed to join project"
        return 1
    fi
}

# Test List Project Members
test_list_members() {
    print_status "SECTION" "TEST 9: List Project Members"
    
    if [ -z "$CURRENT_PROJECT_UID" ]; then
        print_status "FAIL" "No project UID available."
        return 1
    fi
    
    local response=$(api_call "GET" "/projects/$CURRENT_PROJECT_UID/members" "" "200")
    
    if [ -n "$response" ]; then
        local count=$(echo "$response" | grep -o '"id":"[^"]*"' | wc -l)
        print_status "SUCCESS" "Retrieved $count project members"
        return 0
    else
        print_status "FAIL" "Failed to list members"
        return 1
    fi
}

# Test Add Project Member
test_add_member() {
    print_status "SECTION" "TEST 10: Add Project Member"
    
    if [ -z "$CURRENT_PROJECT_UID" ]; then
        print_status "FAIL" "No project UID available."
        return 1
    fi
    
    local member_data="{\"email\": \"testmember$(date +%s)@example.com\", \"role\": \"MEMBER\"}"
    local response=$(api_call "POST" "/projects/$CURRENT_PROJECT_UID/members" "$member_data" "200")
    
    if echo "$response" | grep -q "\"id\""; then
        print_status "SUCCESS" "Member added successfully"
        return 0
    else
        print_status "FAIL" "Failed to add member"
        return 1
    fi
}

# Test Get Project Tasks
test_get_project_tasks() {
    print_status "SECTION" "TEST 11: Get Project Tasks"
    
    if [ -z "$CURRENT_PROJECT_UID" ]; then
        print_status "FAIL" "No project UID available."
        return 1
    fi
    
    local response=$(api_call "GET" "/projects/$CURRENT_PROJECT_UID/tasks" "" "200")
    
    if [ -n "$response" ]; then
        local count=$(echo "$response" | grep -o '"uid":"[^"]*"' | wc -l)
        print_status "SUCCESS" "Retrieved $count tasks"
        return 0
    else
        print_status "FAIL" "Failed to get tasks"
        return 1
    fi
}

# Main test execution
main() {
    print_status "SECTION" "GanttProject Cloud API Test Suite"
    print_status "INFO" "API Base URL: $API_BASE_URL"
    print_status "INFO" "Testing email: $EMAIL"
    print_status "INFO" "Timestamp: $(date)"
    
    local total_tests=0
    local passed_tests=0
    
    # Track which tests pass/fail
    local tests=(
        "test_health"
        "test_signup"
        "test_login"
        "test_list_projects"
        "test_export_project"
        "test_get_project"
        "test_regenerate_invite_code"
        "test_join_project"
        "test_list_members"
        "test_add_member"
        "test_get_project_tasks"
    )
    
    for test in "${tests[@]}"; do
        ((total_tests++))
        if $test; then
            ((passed_tests++))
        else
            # Optionally continue on failure
            :
        fi
    done
    
    # Summary
    print_status "SECTION" "Test Summary"
    echo -e "Total Tests: $total_tests"
    echo -e "Passed: ${GREEN}$passed_tests${NC}"
    echo -e "Failed: ${RED}$((total_tests - passed_tests))${NC}"
    
    if [ $passed_tests -eq $total_tests ]; then
        print_status "SUCCESS" "All tests passed!"
        return 0
    else
        print_status "FAIL" "Some tests failed"
        return 1
    fi
}

# Run main function
main "$@"
