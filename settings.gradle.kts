pluginManagement {
    repositories {
        // 国内网络优先走阿里云镜像
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// 依赖仓库同样优先走阿里云镜像,禁止子模块自己声明仓库。
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        google()
        mavenCentral()
    }
}

rootProject.name = "cockpit-agent"
include(":app", ":agent-core", ":mcp-core", ":mcp-server", ":a2ui-core")
