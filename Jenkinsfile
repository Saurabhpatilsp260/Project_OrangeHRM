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
                bat 'mvn -version'
                bat 'mvn -B clean test -Dsurefire.suiteXmlFiles=testng-ci.xml -Dbrowser=chromium'
                //bat 'mvn -B test -Dsurefire.suiteXmlFiles=testng.xml -Dbrowser=firefox'
                //bat 'mvn -B test -Dsurefire.suiteXmlFiles=testng.xml -Dbrowser=webkit'
            }
        }
    }

   post {
       always {
           archiveArtifacts artifacts: '**/target/surefire-reports/*.xml', allowEmptyArchive: true
           archiveArtifacts artifacts: '**/test-output/**', allowEmptyArchive: true
           archiveArtifacts artifacts: '**/screenshots/**', allowEmptyArchive: true
           archiveArtifacts artifacts: 'reports/*.html', allowEmptyArchive: true
           testNG(
               reportFilenamePattern: '**/testng-results.xml',
               escapeTestDescp: true,
               escapeExceptionMsg: true,
               showFailedBuilds: true
           )
       }
   }


}
