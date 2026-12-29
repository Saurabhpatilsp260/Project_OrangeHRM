pipeline {
    agent any

    environment {
        // Add non-secret environment variables here
        APP_ENV = 'production'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Install & Build') {
            steps {
                echo 'Building project...'
                // Replace with your stack's command:
                // Node.js: sh 'npm ci && npm run build'
                // Maven:   sh 'mvn clean package -DskipTests'
                // Python:  sh 'pip install -r requirements.txt'
                // Docker:  sh 'docker build -t my-app:${BUILD_NUMBER} .'
            }
        }

        stage('Test') {
            steps {
                echo 'Running tests...'
                // Node.js: sh 'npm test'
                // Maven:   sh 'mvn test'
                // Python:  sh 'pytest'
            }
        }

        stage('Deploy') {
            when {
                branch 'main' // Change to 'master' if needed
            }
            steps {
                echo 'Deploying application...'
                // Add your deploy command here (SSH, Docker push, kubectl, etc.)
            }
        }
    }

    post {
        success {
            echo 'Pipeline succeeded!'
        }
        failure {
            echo 'Pipeline failed. Check console output.'
        }
        always {
            cleanWs() // Optional: cleans workspace after each run (requires Workspace Cleanup plugin)
        }
    }
}