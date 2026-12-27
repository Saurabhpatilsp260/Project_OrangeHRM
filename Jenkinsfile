pipeline {
    agent any

    options {
        timestamps()
    }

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
                    mvn -B -Dtest=*Test test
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
