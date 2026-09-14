package com.studentfinancetracker;

import org.junit.platform.suite.api.SelectPackages;
import org.junit.platform.suite.api.Suite;
import org.junit.platform.suite.api.SuiteDisplayName;

/**
 * Runs every unit test in every service. New test classes are picked up automatically.
 * Run from IntelliJ: right-click this class -> Run 'AllTestsSuite'.
 */
@Suite
@SuiteDisplayName("StudentFinanceTracker — all unit tests")
@SelectPackages("com.studentfinancetracker")
public class AllTestsSuite {
}