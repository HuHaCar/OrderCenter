pipeline {
    agent any

    options {
        // 防止两次部署同时执行
        disableConcurrentBuilds()
        timeout(time: 30, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '20'))
    }

    parameters {
        booleanParam(
            name: 'DEPLOY',
            defaultValue: true,
            description: '测试通过后是否部署到腾讯云服务器'
        )
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                bat 'git log -1 --oneline'
            }
        }

        stage('Backend Test') {
            steps {
                dir('backend') {
                    bat '''
                        set "JAVA_HOME=D:\\Users\\ASUS\\AppData\\Local\\Programs\\Oracle\\jdk-21.0.12.1"
                        set "PATH=%JAVA_HOME%\\bin;%PATH%"
                        call mvnw.cmd -B test
                    '''
                }
            }
        }

        stage('Frontend Test and Build') {
            steps {
                dir('frontend') {
                    bat '''
                        set "PATH=D:\\Program Files\\nodejs;%PATH%"
                        if exist node_modules rmdir /s /q node_modules
                        npm config set registry https://registry.npmmirror.com
                        npm config set fetch-retries 5
                        npm config set fetch-retry-mintimeout 20000
                        npm config set fetch-retry-maxtimeout 120000
                        call npm ci || exit /b 1
                        call npm test || exit /b 1
                        call npm run build || exit /b 1
                    '''
                }
            }
        }

        stage('Deploy to Tencent Cloud') {
            when {
                expression { params.DEPLOY }
            }
            steps {
                withCredentials([
                    sshUserPrivateKey(
                        credentialsId: 'tencent-cloud-ssh',
                        keyFileVariable: 'SSH_KEY',
                        usernameVariable: 'SSH_USER'
                    )
                ]) {
                    bat '''
                        set "DEPLOY_KEY=%TEMP%\\order-center-deploy-%RANDOM%.key"
                        copy /Y "%SSH_KEY%" "%DEPLOY_KEY%" >NUL
                        for /f "delims=" %%u in ('whoami') do set "CURRENT_USER=%%u"
                        icacls "%DEPLOY_KEY%" /inheritance:r /grant:r "%CURRENT_USER%:R" >NUL
                        ssh -i "%DEPLOY_KEY%" -o StrictHostKeyChecking=accept-new %SSH_USER%@106.53.67.252 "sudo -n bash -c 'cd /root/order-center && git pull --ff-only origin master && mkdir -p data/uploads && docker compose -f docker-compose.prod.yml --env-file .env.prod up -d --build backend frontend && docker compose -f docker-compose.prod.yml --env-file .env.prod ps'"
                        set "SSH_EXIT=%ERRORLEVEL%"
                        del /Q "%DEPLOY_KEY%" >NUL 2>&1
                        exit /b %SSH_EXIT%
                    '''
                }
            }
        }

        stage('Health Check') {
            when {
                expression { params.DEPLOY }
            }
            steps {
                withCredentials([
                    sshUserPrivateKey(
                        credentialsId: 'tencent-cloud-ssh',
                        keyFileVariable: 'SSH_KEY',
                        usernameVariable: 'SSH_USER'
                    )
                ]) {
                    bat '''
                        set "DEPLOY_KEY=%TEMP%\\order-center-health-%RANDOM%.key"
                        copy /Y "%SSH_KEY%" "%DEPLOY_KEY%" >NUL
                        for /f "delims=" %%u in ('whoami') do set "CURRENT_USER=%%u"
                        icacls "%DEPLOY_KEY%" /inheritance:r /grant:r "%CURRENT_USER%:R" >NUL
                        ssh -i "%DEPLOY_KEY%" -o StrictHostKeyChecking=accept-new %SSH_USER%@106.53.67.252 "for i in $(seq 1 30); do if curl -fsS http://127.0.0.1:8080/api/health; then exit 0; fi; sleep 2; done; exit 1"
                        set "SSH_EXIT=%ERRORLEVEL%"
                        del /Q "%DEPLOY_KEY%" >NUL 2>&1
                        exit /b %SSH_EXIT%
                    '''
                }
            }
        }
    }

    post {
        success {
            echo '构建并部署成功'
        }
        failure {
            echo '构建或部署失败，请查看构建日志'
        }
    }
}
