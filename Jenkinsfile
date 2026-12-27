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
                bat '''
                    echo Branch: %GIT_BRANCH% Commit: %GIT_COMMIT%
                    mvn -version
                    if exist pom.xml (
                        mvn -B test
                    ) else (
                        echo No pom.xml found - sample check passed
                    )
                '''
            }
        }
    }

    post {
        always {
            archiveArtifacts artifacts: '**/target/surefire-reports/*.xml', allowEmptyArchive: true
            archiveArtifacts artifacts: '**/test-output/**', allowEmptyArchive: true
            archiveArtifacts artifacts: '**/screenshots/**', allowEmptyArchive: true
            testng '**/target/surefire-reports/testng-results.xml,**/test-output/testng-results.xml'
        }
    }
}
