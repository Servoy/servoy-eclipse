package com.servoy.eclipse.exporter.mobile.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MobileLaunchUtilsTest
{
	@Test
	void warFileNameIsTheSolutionName()
	{
		assertEquals("mySolution", MobileLaunchUtils.getWarFileName("mySolution"));
	}

	@Test
	void applicationUrlAppendsWarNameAndIndexPage()
	{
		assertEquals("http://host:8080/mySol/index.html", MobileLaunchUtils.getApplicationURL("http://host:8080/", "mySol"));
	}

	@Test
	void defaultApplicationUrlUsesLocalhostAndPort()
	{
		assertEquals("http://localhost:8081/mySol/index.html", MobileLaunchUtils.getDefaultApplicationURL("mySol", 8081));
	}
}
