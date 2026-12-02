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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.datasource.ConnectionProxy;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;

/**
 * 在连接借出时把当前租户写入 PostgreSQL session 变量，并在归还前清理，
 * 让迁移脚本里启用的 RLS 策略真正拿到 {@code app.current_tenant_id}。
 *
 * <p>默认只对 PostgreSQL 生效，避免 H2 等测试数据库因不支持 {@code set_config} 而失败。
 * 每次 checkout 都重新设置，天然覆盖池中上一次使用残留的租户。
 */
public class TenantAwareDataSource extends DelegatingDataSource {

    private static final Logger LOG = LoggerFactory.getLogger(TenantAwareDataSource.class);

    private final TenantConnectionPreparer preparer;
    private final boolean forceEnabled;

    public TenantAwareDataSource(DataSource targetDataSource,
                                 TenantConnectionPreparer preparer,
                                 boolean forceEnabled) {
        super(targetDataSource);
        this.preparer = preparer;
        this.forceEnabled = forceEnabled;
    }

    @Override
    public Connection getConnection() throws SQLException {
        return prepare(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return prepare(super.getConnection(username, password));
    }

    private Connection prepare(Connection connection) throws SQLException {
        boolean shouldPrepare = false;
        try {
            shouldPrepare = forceEnabled || isPostgres(connection);
        } catch (SQLException | RuntimeException ex) {
            LOG.warn("Unable to inspect database product for tenant-aware connection: {}", ex.getMessage());
        }
        if (!shouldPrepare) {
            return connection;
        }
        try {
            preparer.prepare(connection);
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        try {
                            preparer.reset(connection);
                        } catch (SQLException ex) {
                            LOG.warn("Failed to reset tenant session variable after transaction", ex);
                        }
                    }
                });
                return connection;
            }
            return resetOnCloseProxy(connection, preparer);
        } catch (SQLException | RuntimeException ex) {
            try {
                connection.close();
            } catch (SQLException closeFailure) {
                ex.addSuppressed(closeFailure);
            }
            throw ex;
        }
    }

    private static boolean isPostgres(Connection connection) throws SQLException {
        String product = connection.getMetaData() == null
                ? null
                : connection.getMetaData().getDatabaseProductName();
        return product != null && product.toLowerCase(Locale.ROOT).contains("postgresql");
    }

    /**
     * 非事务连接归还连接池前清理 session 变量；事务连接交给
     * {@link TransactionSynchronization#afterCompletion(int)} 清理，避免提前重置。
     */
    private static Connection resetOnCloseProxy(Connection target, TenantConnectionPreparer preparer) {
        return (Connection) Proxy.newProxyInstance(
                TenantAwareDataSource.class.getClassLoader(),
                new Class<?>[]{Connection.class, ConnectionProxy.class},
                (proxy, method, args) -> {
                    if ("getTargetConnection".equals(method.getName())) {
                        return target;
                    }
                    if ("close".equals(method.getName()) && (args == null || args.length == 0)) {
                        try {
                            preparer.reset(target);
                        } finally {
                            target.close();
                        }
                        return null;
                    }
                    try {
                        return method.invoke(target, args == null ? new Object[0] : args);
                    } catch (InvocationTargetException ex) {
                        throw ex.getCause();
                    }
                });
    }
}
