pipeline {
    agent any

    triggers {
        githubPush()
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Build & Test') {
            steps {
                bat '''
                    echo Branch: %GIT_BRANCH% | Commit: %GIT_COMMIT%
                    java -version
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
            archiveArtifacts artifacts: '**/target/surefire-reports/*.xml,**/test-output/**,**/screenshots/**', allowEmptyArchive: true
        }
    }
}
