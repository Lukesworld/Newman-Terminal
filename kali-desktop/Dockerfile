FROM kalilinux/kali-rolling
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends xfce4 xfce4-terminal tigervnc-standalone-server novnc websockify dbus-x11 curl ca-certificates && apt-get clean && rm -rf /var/lib/apt/lists/*
RUN useradd -m -s /bin/bash kali && mkdir -p /home/kali/.vnc && chown -R kali:kali /home/kali
COPY start-desktop.sh /usr/local/bin/start-desktop
RUN chmod +x /usr/local/bin/start-desktop
USER kali
WORKDIR /home/kali
EXPOSE 6080
CMD ["/usr/local/bin/start-desktop"]
