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

package com.miracle.ai.seahorse.agent.adapters.repository.jdbc;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.ConnectionProxy;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TenantAwareDataSourceTests {

    @Test
    void preparesAndResetsPostgresConnectionBeforeReturningToPool() throws SQLException {
        DataSource target = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(metaData.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(connection.getMetaData()).thenReturn(metaData);
        when(target.getConnection()).thenReturn(connection);
        TenantConnectionPreparer preparer = mock(TenantConnectionPreparer.class);

        Connection borrowed = new TenantAwareDataSource(target, preparer, false).getConnection();
        borrowed.close();

        verify(preparer).prepare(connection);
        verify(preparer).reset(connection);
        verify(connection).close();
        assertTrue(borrowed instanceof ConnectionProxy);
    }

    @Test
    void skipsNonPostgresByDefault() throws SQLException {
        DataSource target = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(metaData.getDatabaseProductName()).thenReturn("H2");
        when(connection.getMetaData()).thenReturn(metaData);
        when(target.getConnection()).thenReturn(connection);
        TenantConnectionPreparer preparer = mock(TenantConnectionPreparer.class);

        new TenantAwareDataSource(target, preparer, false).getConnection();

        verifyNoInteractions(preparer);
    }

    @Test
    void forceEnabledAppliesToAnyDatabase() throws SQLException {
        DataSource target = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(metaData.getDatabaseProductName()).thenReturn("H2");
        when(connection.getMetaData()).thenReturn(metaData);
        when(target.getConnection()).thenReturn(connection);
        TenantConnectionPreparer preparer = mock(TenantConnectionPreparer.class);

        Connection borrowed = new TenantAwareDataSource(target, preparer, true).getConnection();
        borrowed.close();

        verify(preparer).prepare(connection);
        verify(preparer).reset(connection);
    }
}
