/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.miracle.ai.seahorse.agent.kernel.tenant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TenantContextTests {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void setRejectsNullAndBlankTenantIds() {
        assertThrows(IllegalArgumentException.class, () -> TenantContext.set(null));
        assertThrows(IllegalArgumentException.class, () -> TenantContext.set(""));
        assertThrows(IllegalArgumentException.class, () -> TenantContext.set("   "));
        assertFalse(TenantContext.isSet());
    }

    @Test
    void setTrimsTenantId() {
        TenantContext.set("  tenant-a  ");

        assertTrue(TenantContext.isSet());
        assertEquals("tenant-a", TenantContext.get());
        assertEquals("tenant-a", TenantContext.require());
        assertEquals("tenant-a", TenantContext.captureRequired());
    }

    @Test
    void requireRejectsMissingTenantWhileGetKeepsDefaultReadCompatibility() {
        assertFalse(TenantContext.isSet());
        assertNull(TenantContext.capture());
        assertEquals(TenantConstants.DEFAULT_TENANT_ID, TenantContext.get());
        assertThrows(IllegalStateException.class, TenantContext::require);
        assertThrows(IllegalStateException.class, TenantContext::captureRequired);
    }

    @Test
    void restoreRejectsBlankAndNullClears() {
        TenantContext.set("tenant-a");

        assertThrows(IllegalArgumentException.class, () -> TenantContext.restore(" "));
        assertEquals("tenant-a", TenantContext.require());

        TenantContext.restore(null);
        assertFalse(TenantContext.isSet());
    }

    @Test
    void restoreSetsTrimmedTenantId() {
        TenantContext.restore(" tenant-b ");

        assertEquals("tenant-b", TenantContext.require());
    }
}
