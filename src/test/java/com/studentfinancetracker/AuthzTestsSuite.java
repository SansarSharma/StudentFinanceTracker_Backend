package com.studentfinancetracker;

import org.junit.platform.suite.api.IncludeTags;
import org.junit.platform.suite.api.SelectPackages;
import org.junit.platform.suite.api.Suite;
import org.junit.platform.suite.api.SuiteDisplayName;

/** Runs only the authorization/ownership tests (everything tagged "authz"), across all services. */
@Suite
@SuiteDisplayName("StudentFinanceTracker — authorization tests")
@SelectPackages("com.studentfinancetracker")
@IncludeTags("authz")
public class AuthzTestsSuite {
}