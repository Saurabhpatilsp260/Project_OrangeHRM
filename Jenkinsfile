pipeline {
    agent any

    stages {
        stage('Build & Test') {
            steps {
                bat 'mvn clean test -DsuiteXmlFile=testng.xml'
            }
        }
    }

    post {
        always {
            // Publish native TestNG report (works whether tests pass or fail)
            testNG(
                reportFilenamePattern: '**/testng-results.xml',
                showFailedBuilds: true
            )

            // Optional: save HTML reports (emailable-report.html / index.html) as downloadable artifacts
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