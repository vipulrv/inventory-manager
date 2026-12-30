# Inventory Manager (Spring Boot + PostgreSQL)

## One-time database setup
    sudo -u postgres psql -c "CREATE USER inventory WITH PASSWORD 'inventory';"
    sudo -u postgres psql -c "CREATE DATABASE inventory OWNER inventory;"

## Run
    ./mvnw spring-boot:run     (Windows cmd/PowerShell: mvnw.cmd spring-boot:run)
Open http://localhost:8080 (tables are created automatically; sample data loads on first run).

## Custom DB settings
Set DB_URL, DB_USER, DB_PASSWORD, e.g.
    DB_URL=jdbc:postgresql://dbhost:5432/mydb DB_USER=me DB_PASSWORD=secret mvn spring-boot:run
