pipeline {
    agent any

    tools {
        maven 'MVN_HOME'
    }

    stages {
        stage('Build & Test') {
            steps {
                bat 'mvn clean test -DsuiteXmlFile=testng.xml'
            }
        }
    }

    post {
        always {
            testNG(
                reportFilenamePattern: '**/testng-results.xml',
                showFailedBuilds: true
            )
            archiveArtifacts artifacts: '**/surefire-reports/**, **/test-output/**', allowEmptyArchive: true
        }
        success {
            echo 'Pipeline succeeded!'
        }
        failure {
            echo 'Pipeline failed. Check TestNG Results or Console Output.'
        }
    }
}