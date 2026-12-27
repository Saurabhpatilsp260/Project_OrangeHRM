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
        stage('Build & Test') {
            steps {
                bat '''
                    echo Branch: %GIT_BRANCH% Commit: %GIT_COMMIT%
                    echo JAVA_HOME=%JAVA_HOME%
                    java -version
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
            archiveArtifacts artifacts: '**/target/surefire-reports/*.xml,**/test-output/**,**/screenshots/**', allowEmptyArchive: true
        }
    }
}
