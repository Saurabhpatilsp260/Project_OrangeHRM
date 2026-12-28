pipeline {
    agent any

    tools {
        jdk 'jdk21'
        maven 'MVN_HOME'
    }

    triggers {
        githubPush()
    }

    stages {
        stage('Compile & Install Playwright Browsers') {
            steps {
                bat 'mvn -version'
                bat 'mvn -B clean test-compile'
                bat 'mvn -B exec:java -e -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium firefox webkit"'
            }
        }

        stage('Run TestNG Suite') {
            steps {
                // Omit -Dbrowser so testng.xml runs each <test> block on its own browser (chromium, firefox, webkit)
                bat 'mvn -B test -DsuiteXmlFile=testng.xml -Dheadless=true'
            }
        }
    }

    post {
        always {
            archiveArtifacts artifacts: '**/target/surefire-reports/**', allowEmptyArchive: true
            archiveArtifacts artifacts: '**/test-output/**', allowEmptyArchive: true
            archiveArtifacts artifacts: '**/screenshots/**', allowEmptyArchive: true
            archiveArtifacts artifacts: '**/reports/*.html', allowEmptyArchive: true
            testNG(
                reportFilenamePattern: '**/target/surefire-reports/testng-results.xml',
                escapeTestDescp: true,
                escapeExceptionMsg: true,
                showFailedBuilds: true
            )
        }
    }
}
