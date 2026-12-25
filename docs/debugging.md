# Debuging

This guide helps you debug KLoadGen in plugin mode with an IDE.

## Using IntelliJ IDEA

- Create a remote JVM configuration, should look like this:

![debug-configuration.png](images%2Fdebug-configuration.png)

- Now copy the Command line argument.

## - Windows

Open the file: `apache-jmeter-<version>\bin\jmeter.bat` whit any editor and paste the command on this 2 lines:

![debug-jmeter-bat.png](images%2Fdebug-jmeter-bat.png)


## - MacOS

Open the file: `apache-jmeter-<version>\bin\jmeter.sh` whit any editor and paste the command on this line:

![debug-jmeter-sh.png](images%2Fdebug-jmeter-sh.png)


## While Debuging

Now you can debug while you ejecute Jmeter.

Remember to create a new `kloadgen-<version>.jar` file and move it to Jmeter files, to apply
the changes you made in the code.
## Blazemeter / remote connectivity troubleshooting

- Verify the JMeter version installed in Blazemeter matches the KLoadGen build (JMeter 5.6.3+).
- Ensure the KLoadGen JAR and dependencies are available in the Blazemeter test plan classpath; check the plugin starts without class loading errors.
- Check outbound connectivity from the load generators to the Kafka bootstrap brokers and Schema Registry (firewall/allow-list).
- Use kafka-console-consumer or a small non-KLoadGen producer from the same environment to isolate network/TLS problems.
- Enable DEBUG logging for com.sngular.kloadgen and org.apache.kafka.clients in log4j2/log4j properties.



