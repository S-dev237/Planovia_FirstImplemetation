#!/usr/bin/env python3
"""
GanttProject Cloud API Test Client
Tests all Planovia REST endpoints with comprehensive reporting
"""

import requests
import json
import sys
from datetime import datetime
from typing import Optional, Dict, Any, Tuple
from urllib.parse import urljoin
import argparse

class Colors:
    HEADER = '\033[95m'
    BLUE = '\033[94m'
    CYAN = '\033[96m'
    GREEN = '\033[92m'
    YELLOW = '\033[93m'
    RED = '\033[91m'
    ENDC = '\033[0m'
    BOLD = '\033[1m'
    UNDERLINE = '\033[4m'

class TestClient:
    def __init__(self, base_url: str, email: str, password: str, verbose: bool = False):
        self.base_url = base_url.rstrip('/')
        self.email = email
        self.password = password
        self.verbose = verbose
        self.session = requests.Session()
        self.auth_token = None
        self.current_user = None
        self.current_project_uid = None
        self.invite_code = None
        self.test_results = []
        
    def _print(self, color: str, prefix: str, message: str):
        """Print colored output"""
        timestamp = datetime.now().strftime("%H:%M:%S")
        print(f"{color}[{timestamp}] {prefix}{Colors.ENDC} {message}")
    
    def info(self, message: str):
        self._print(Colors.BLUE, "ℹ", message)
    
    def success(self, message: str):
        self._print(Colors.GREEN, "✓", message)
    
    def warning(self, message: str):
        self._print(Colors.YELLOW, "⚠", message)
    
    def error(self, message: str):
        self._print(Colors.RED, "✗", message)
    
    def section(self, title: str):
        print()
        print(f"{Colors.BOLD}{Colors.YELLOW}{'='*60}{Colors.ENDC}")
        print(f"{Colors.BOLD}{Colors.YELLOW}{title}{Colors.ENDC}")
        print(f"{Colors.BOLD}{Colors.YELLOW}{'='*60}{Colors.ENDC}\n")
    
    def api_call(self, method: str, endpoint: str, data: Optional[Dict] = None, 
                 expected_status: int = 200) -> Tuple[bool, Dict[str, Any]]:
        """Make API call and return (success, response_data)"""
        url = urljoin(self.base_url, endpoint)
        
        headers = {}
        if self.auth_token:
            headers['Authorization'] = f'Bearer {self.auth_token}'
        
        if self.verbose:
            self.info(f"{method} {endpoint}")
            if data:
                self.info(f"Request body: {json.dumps(data, indent=2)}")
        
        try:
            if method == "GET":
                response = self.session.get(url, headers=headers)
            elif method == "POST":
                response = self.session.post(url, json=data, headers=headers)
            elif method == "PUT":
                response = self.session.put(url, json=data, headers=headers)
            else:
                self.error(f"Unknown HTTP method: {method}")
                return False, {}
            
            if self.verbose:
                self.info(f"Response status: {response.status_code}")
                if response.text:
                    try:
                        self.info(f"Response body: {json.dumps(response.json(), indent=2)}")
                    except:
                        self.info(f"Response body: {response.text[:500]}")
            
            if response.status_code == expected_status:
                try:
                    return True, response.json() if response.text else {}
                except:
                    return True, {}
            else:
                self.error(f"Expected {expected_status}, got {response.status_code}")
                if response.text:
                    self.error(f"Response: {response.text[:200]}")
                return False, {}
                
        except requests.exceptions.RequestException as e:
            self.error(f"Request failed: {str(e)}")
            return False, {}
    
    def record_test(self, test_name: str, passed: bool, message: str = ""):
        """Record test result"""
        self.test_results.append({
            'name': test_name,
            'passed': passed,
            'message': message
        })
        if passed:
            self.success(test_name + (" - " + message if message else ""))
        else:
            self.error(test_name + (" - " + message if message else ""))
    
    def test_health(self):
        """Test: Health Check"""
        self.section("TEST 1: Health Check")
        success, data = self.api_call("GET", "/health")
        
        if success and data.get("status") == "ok":
            self.record_test("Health Check", True, "Server is healthy")
            return True
        else:
            self.record_test("Health Check", False, "Server health check failed")
            return False
    
    def test_signup(self):
        """Test: User Signup"""
        self.section("TEST 2: User Signup")
        payload = {
            "email": self.email,
            "password": self.password
        }
        success, data = self.api_call("POST", "/auth/signup", payload)
        
        if success and "id" in data:
            self.current_user = data.get("id")
            self.record_test("Signup", True, f"User ID: {self.current_user}")
            return True
        else:
            self.record_test("Signup", False, "Failed to create user account")
            return False
    
    def test_login(self):
        """Test: User Login"""
        self.section("TEST 3: User Login")
        payload = {
            "email": self.email,
            "password": self.password
        }
        success, data = self.api_call("POST", "/auth/login", payload)
        
        if success and "token" in data:
            self.auth_token = data.get("token")
            self.current_user = data.get("user", {}).get("id")
            self.record_test("Login", True, f"Token obtained: {self.auth_token[:20]}...")
            return True
        else:
            self.record_test("Login", False, "Failed to authenticate")
            return False
    
    def test_list_projects(self):
        """Test: List Projects"""
        self.section("TEST 4: List Projects")
        success, data = self.api_call("GET", "/projects")
        
        if success and isinstance(data, list):
            project_count = len(data)
            message = f"Found {project_count} project(s)"
            
            # Extract first project UID if available
            if project_count > 0 and "uid" in data[0]:
                self.current_project_uid = data[0]["uid"]
                message += f", first: {self.current_project_uid}"
            
            self.record_test("List Projects", True, message)
            return True
        else:
            self.record_test("List Projects", False, "Failed to list projects")
            return False
    
    def test_export_project(self):
        """Test: Create/Export Project"""
        self.section("TEST 5: Create/Export Project")
        timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
        payload = {
            "name": f"Test Project {timestamp}",
            "description": f"Test project created at {datetime.now()}"
        }
        success, data = self.api_call("POST", "/projects/export", payload)
        
        if success and "uid" in data:
            self.current_project_uid = data.get("uid")
            self.record_test("Export Project", True, f"Project UID: {self.current_project_uid}")
            return True
        else:
            self.record_test("Export Project", False, "Failed to create project")
            return False
    
    def test_get_project(self):
        """Test: Get Project Details"""
        self.section("TEST 6: Get Project Details")
        if not self.current_project_uid:
            self.record_test("Get Project", False, "No project UID available")
            return False
        
        endpoint = f"/projects/{self.current_project_uid}"
        success, data = self.api_call("GET", endpoint)
        
        if success and "uid" in data:
            project_name = data.get("name", "Unknown")
            self.record_test("Get Project", True, f"Project: {project_name}")
            return True
        else:
            self.record_test("Get Project", False, "Failed to retrieve project")
            return False
    
    def test_regenerate_invite_code(self):
        """Test: Regenerate Invite Code"""
        self.section("TEST 7: Regenerate Invite Code")
        if not self.current_project_uid:
            self.record_test("Invite Code", False, "No project UID available")
            return False
        
        endpoint = f"/projects/{self.current_project_uid}/invite-code"
        success, data = self.api_call("POST", endpoint)
        
        if success and "inviteCode" in data:
            self.invite_code = data.get("inviteCode")
            self.record_test("Invite Code", True, f"Code: {self.invite_code}")
            return True
        else:
            self.record_test("Invite Code", False, "Failed to generate invite code")
            return False
    
    def test_join_project(self):
        """Test: Join Project with Invite Code"""
        self.section("TEST 8: Join Project with Invite Code")
        if not self.invite_code:
            self.warning("Skipping join test - no invite code available")
            return True
        
        payload = {"inviteCode": self.invite_code}
        success, data = self.api_call("POST", "/projects/join", payload)
        
        if success and "uid" in data:
            self.record_test("Join Project", True, f"Joined project: {data.get('uid')}")
            return True
        else:
            self.record_test("Join Project", False, "Failed to join project")
            return False
    
    def test_list_members(self):
        """Test: List Project Members"""
        self.section("TEST 9: List Project Members")
        if not self.current_project_uid:
            self.record_test("List Members", False, "No project UID available")
            return False
        
        endpoint = f"/projects/{self.current_project_uid}/members"
        success, data = self.api_call("GET", endpoint)
        
        if success and isinstance(data, list):
            member_count = len(data)
            self.record_test("List Members", True, f"Found {member_count} member(s)")
            return True
        else:
            self.record_test("List Members", False, "Failed to list members")
            return False
    
    def test_add_member(self):
        """Test: Add Project Member"""
        self.section("TEST 10: Add Project Member")
        if not self.current_project_uid:
            self.record_test("Add Member", False, "No project UID available")
            return False
        
        timestamp = int(datetime.now().timestamp())
        payload = {
            "email": f"testmember{timestamp}@example.com",
            "role": "MEMBER"
        }
        
        endpoint = f"/projects/{self.current_project_uid}/members"
        success, data = self.api_call("POST", endpoint, payload)
        
        if success and "id" in data:
            self.record_test("Add Member", True, f"Added: {data.get('email')}")
            return True
        else:
            self.record_test("Add Member", False, "Failed to add member")
            return False
    
    def test_get_project_tasks(self):
        """Test: Get Project Tasks"""
        self.section("TEST 11: Get Project Tasks")
        if not self.current_project_uid:
            self.record_test("Get Tasks", False, "No project UID available")
            return False
        
        endpoint = f"/projects/{self.current_project_uid}/tasks"
        success, data = self.api_call("GET", endpoint)
        
        if success:
            tasks = data.get("tasks", []) if isinstance(data, dict) else data
            task_count = len(tasks) if isinstance(tasks, list) else 0
            self.record_test("Get Tasks", True, f"Found {task_count} task(s)")
            return True
        else:
            self.record_test("Get Tasks", False, "Failed to retrieve tasks")
            return False
    
    def print_summary(self):
        """Print test summary"""
        self.section("TEST SUMMARY")
        
        total = len(self.test_results)
        passed = sum(1 for t in self.test_results if t['passed'])
        failed = total - passed
        
        print(f"Total Tests:  {total}")
        print(f"Passed:       {Colors.GREEN}{passed}{Colors.ENDC}")
        print(f"Failed:       {Colors.RED}{failed}{Colors.ENDC}")
        print()
        
        if failed > 0:
            print(f"{Colors.RED}Failed Tests:{Colors.ENDC}")
            for test in self.test_results:
                if not test['passed']:
                    msg = f" - {test['message']}" if test['message'] else ""
                    print(f"  • {test['name']}{msg}")
        
        print()
        if failed == 0:
            print(f"{Colors.GREEN}{Colors.BOLD}✓ All tests passed!{Colors.ENDC}")
            return 0
        else:
            print(f"{Colors.RED}{Colors.BOLD}✗ Some tests failed{Colors.ENDC}")
            return 1
    
    def run_all_tests(self):
        """Run all tests"""
        print(f"\n{Colors.BOLD}{Colors.CYAN}")
        print("╔═══════════════════════════════════════════════════════╗")
        print("║     GanttProject Cloud API Test Suite v1.0           ║")
        print("╚═══════════════════════════════════════════════════════╝")
        print(f"{Colors.ENDC}\n")
        
        self.info(f"API Base URL: {self.base_url}")
        self.info(f"Test Email: {self.email}")
        self.info(f"Timestamp: {datetime.now()}\n")
        
        tests = [
            self.test_health,
            self.test_signup,
            self.test_login,
            self.test_list_projects,
            self.test_export_project,
            self.test_get_project,
            self.test_regenerate_invite_code,
            self.test_join_project,
            self.test_list_members,
            self.test_add_member,
            self.test_get_project_tasks,
        ]
        
        for test in tests:
            try:
                test()
            except Exception as e:
                self.error(f"Test {test.__name__} raised exception: {str(e)}")
                self.record_test(test.__name__, False, str(e))
        
        return self.print_summary()

def main():
    parser = argparse.ArgumentParser(
        description='GanttProject Cloud API Test Client',
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog='''
Examples:
  %(prog)s                                           # Use defaults
  %(prog)s --url http://localhost:8080/api          # Custom URL
  %(prog)s --verbose                                # Verbose output
  %(prog)s --email test@example.com --password pass # Custom credentials
        '''
    )
    
    parser.add_argument('--url', default='http://localhost:8080/api',
                        help='API base URL (default: http://localhost:8080/api)')
    parser.add_argument('--email', default='kariskam222@gmail.com',
                        help='Test email (default: kariskam222@gmail.com)')
    parser.add_argument('--password', default='qwertyuiop2@',
                        help='Test password (default: qwertyuiop2@)')
    parser.add_argument('--verbose', '-v', action='store_true',
                        help='Enable verbose output')
    
    args = parser.parse_args()
    
    client = TestClient(
        base_url=args.url,
        email=args.email,
        password=args.password,
        verbose=args.verbose
    )
    
    return client.run_all_tests()

if __name__ == '__main__':
    sys.exit(main())
