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

package com.miracle.ai.seahorse.agent.adapters.spring;

import com.miracle.ai.seahorse.agent.adapters.web.AdvancedFeatureGate;
import com.miracle.ai.seahorse.agent.ports.outbound.readiness.ReadinessProbePort;
import com.miracle.ai.seahorse.agent.ports.outbound.readiness.ReadinessProbePort.ComponentStatus;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SeahorseAgentReadinessDatabaseProbeTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SeahorseAgentReadinessAutoConfiguration.class))
            .withBean(AdvancedFeatureGate.class, AdvancedFeatureGate::allEnabledForTests);

    @Test
    void databaseProbeValidatesRealConnectionAndReportsProductName() {
        contextRunner
                .withBean(DataSource.class, () -> new DriverManagerDataSource(
                        "jdbc:h2:mem:readiness-database-probe;DB_CLOSE_DELAY=-1", "sa", ""))
                .run(context -> {
                    assertThat(context).hasNotFailed();

                    ComponentStatus status = context.getBean(ReadinessProbePort.class)
                            .probeComponents()
                            .get("database");
                    assertThat(status.available()).isTrue();
                    assertThat(status.adapterType()).isEqualTo("H2");
                    assertThat(status.detail()).isEqualTo("connection validated");
                });
    }

    @Test
    void databaseProbeReportsUnavailableWhenConnectionIsInvalid() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(false);

        contextRunner.withBean(DataSource.class, () -> dataSource).run(context -> {
            assertThat(context).hasNotFailed();

            ComponentStatus status = context.getBean(ReadinessProbePort.class)
                    .probeComponents()
                    .get("database");
            assertThat(status.available()).isFalse();
            assertThat(status.detail()).contains("database connection validation failed");
        });
    }

    @Test
    void databaseProbeRedactsCredentialsFromFailureMessages() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(
                new SQLException("connection failed password=hunter2 api_key=sk-secret-token"));

        contextRunner.withBean(DataSource.class, () -> dataSource).run(context -> {
            assertThat(context).hasNotFailed();

            ComponentStatus status = context.getBean(ReadinessProbePort.class)
                    .probeComponents()
                    .get("database");
            assertThat(status.available()).isFalse();
            assertThat(status.detail())
                    .contains("database probe failed")
                    .contains("[REDACTED]")
                    .doesNotContain("hunter2")
                    .doesNotContain("sk-secret-token");
        });
    }

    @Test
    void databaseProbeReportsUnavailableWhenDataSourceMissing() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            ComponentStatus status = context.getBean(ReadinessProbePort.class)
                    .probeComponents()
                    .get("database");
            assertThat(status.available()).isFalse();
            assertThat(status.detail()).contains("DataSource not available");
        });
    }
}
