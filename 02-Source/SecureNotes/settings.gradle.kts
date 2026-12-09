// 仓库说明：默认使用国内镜像（沙箱/内网环境无法访问 google()/mavenCentral() 官方域名）。
// 若在可直连官方源的环境构建，把下面各 maven { ... } 还原为：
//   pluginManagement  -> google() / mavenCentral() / gradlePluginPortal()
//   dependencyResolutionManagement -> google() / mavenCentral()
pluginManagement {
    repositories {
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/") }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/") }
    }
}

rootProject.name = "SecureNotes"
include(":app")
