pipeline {
    agent any

    tools {
        jdk 'JDK-22'
        maven 'MVN_HOME'
    }

    triggers {
        githubPush()
    }

    stages {
        stage('Build & Test') {
            steps {
                bat 'mvn -version'
                bat 'mvn -B clean test -Dsurefire.suiteXmlFiles=testng.xml'
            }
        }
    }

    post {
        always {
            archiveArtifacts artifacts: '**/target/surefire-reports/*.xml', allowEmptyArchive: true
            archiveArtifacts artifacts: '**/test-output/**', allowEmptyArchive: true
            archiveArtifacts artifacts: '**/screenshots/**', allowEmptyArchive: true
            testNG(
                reportFilenamePattern: '**/testng-results.xml',
                escapeTestDescs: true,
                escapeExceptionMsg: true,
                showFailedBuilds: true
            )
        }
    }
}
