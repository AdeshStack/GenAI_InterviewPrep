FROM eclipse-temurin:23-jdk

ARG JAR_FILE=target/*.jar

COPY ${JAR_FILE} interviewprep.jar

ENTRYPOINT ["java","-jar","/interviewprep.jar"]

EXPOSE 8094