package com.itheima.config;

import com.itheima.interceptor.TableChangeLogInterceptor;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;

@Configuration
@MapperScan(
        basePackages = "com.itheima.mapper.second",
        sqlSessionFactoryRef = "secondSqlSessionFactory"
)
public class SecondDataSourceConfig {

    @Bean(name = "secondDataSource")
    @ConfigurationProperties(prefix = "spring.datasource.second")
    public DataSource secondDataSource() {
        return DataSourceBuilder.create().build();
    }

    @Bean(name = "secondSqlSessionFactory")
    public SqlSessionFactory secondSqlSessionFactory(
            @Qualifier("secondDataSource") DataSource dataSource) throws Exception {
        SqlSessionFactoryBean sessionFactory = new SqlSessionFactoryBean();
        sessionFactory.setDataSource(dataSource);
        sessionFactory.setTypeAliasesPackage("com.itheima.pojo");
        // Oracle 下 MyBatis 绑定 null 默认用 JdbcType.OTHER 会报 "Invalid column type: 1111"
        // 统一改为 VARCHAR，避免字段不传值时报 TypeException
        org.apache.ibatis.session.Configuration configuration =
                new org.apache.ibatis.session.Configuration();
        configuration.setJdbcTypeForNull(org.apache.ibatis.type.JdbcType.VARCHAR);
        // 不全局开启下划线转驼峰：second 数据源 mapper 众多，避免影响既有别名映射；
        // 主计划档显示字段改用「直接以 POJO 属性名作 SQL 别名」的方式处理。
        sessionFactory.setConfiguration(configuration);
        // 2026-11-30 新增：sfahuc_t / sfamuc_t 的 UPDATE/DELETE 自动写 logjuc_t 变更日志。
        // 只挂在 second(ERP) 数据源上，避免影响 primary/third 的 MySQL 库；
        // 拦截器内部只处理白名单表，其余 SQL 原样放行。
        sessionFactory.setPlugins(new Interceptor[]{new TableChangeLogInterceptor()});
        return sessionFactory.getObject();
    }

    @Bean(name = "secondSqlSessionTemplate")
    public SqlSessionTemplate secondSqlSessionTemplate(
            @Qualifier("secondSqlSessionFactory") SqlSessionFactory sqlSessionFactory) {
        return new SqlSessionTemplate(sqlSessionFactory);
    }

    @Bean(name = "secondTransactionManager")
    public PlatformTransactionManager secondTransactionManager(
            @Qualifier("secondDataSource") DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }
}
