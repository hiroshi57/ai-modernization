/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  The ASF licenses this file to You
 * under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.  For additional information regarding
 * copyright in this work, please see the NOTICE file in the top level
 * directory of this distribution.
 */

package org.apache.roller.weblogger.util;

import org.apache.roller.weblogger.WebloggerException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests the server-side request forgery guard on trackback destinations.
 * IP literals are used so the checks never depend on DNS resolution.
 */
public class TrackbackTest {

    private static final String[] BLOCKED = {
            "http://127.0.0.1/tb",              // loopback
            "http://169.254.169.254/meta-data", // link-local (cloud metadata)
            "http://10.1.2.3/tb",               // private
            "http://172.16.5.5/tb",             // private
            "http://192.168.0.1/tb",            // private
            "http://[::1]/tb",                  // IPv6 loopback
            "http://[fd00::1]/tb",              // IPv6 unique-local
            "http://224.0.0.1/tb",              // multicast
            "ftp://8.8.8.8/tb",                 // non-http scheme
            "mailto:someone@example.com"        // no host
    };

    private static final String[] ALLOWED = {
            "http://8.8.8.8/tb",
            "https://1.1.1.1/tb"
    };

    @Test
    public void rejectsNonRoutableOrNonHttpDestinations() {
        for (String url : BLOCKED) {
            assertThrows(WebloggerException.class,
                    () -> Trackback.assertPublicHttpDestination(url),
                    "expected to block " + url);
        }
    }

    @Test
    public void allowsPublicHttpDestinations() {
        for (String url : ALLOWED) {
            assertDoesNotThrow(() -> Trackback.assertPublicHttpDestination(url),
                    "expected to allow " + url);
        }
    }
}
