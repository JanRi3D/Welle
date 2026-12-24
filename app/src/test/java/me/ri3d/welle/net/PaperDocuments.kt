package me.ri3d.welle.net

/** Documents like those of real broadcasters, only shorter. */
internal object PaperDocuments {
    /** Two stations, one with everything and one with little, and before them the logo of the broadcaster. */
    val SI = """<?xml version="1.0" encoding="UTF-8"?>
<serviceInformation xmlns="http://www.worlddab.org/schemas/spi/31" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
    xsi:schemaLocation="http://www.worlddab.org/schemas/spi/31 spi_31.xsd" creationTime="2026-12-20T03:00:00+01:00" originator="Südwest &amp; Söhne" xml:lang="de">
  <services>
    <serviceProvider>
      <mediumName>Südwest</mediumName>
      <mediaDescription><multimedia type="logo_unrestricted" mimeValue="image/png" url="http://epg.example.de/logos/haus.png" width="320" height="320"/></mediaDescription>
    </serviceProvider>
    <service>
      <shortName>SWR3</shortName>
      <mediumName>SWR3</mediumName>
      <longName>SWR3 – Hörer &gt; Quote</longName>
      <mediaDescription><shortDescription>Größte Hits, schönste Grüße aus Baden-Baden</shortDescription></mediaDescription>
      <mediaDescription><multimedia type="logo_colour_square" url="/logos/swr3_32.png"/></mediaDescription>
      <mediaDescription><multimedia type="logo_unrestricted" mimeValue="image/png" url="../../../logos/swr3_128.png" width="128" height="128"/></mediaDescription>
      <mediaDescription><multimedia type="logo_unrestricted" mimeValue="image/jpeg" url="//cdn.example.de/swr3 quer.jpg" width="320" height="240"/></mediaDescription>
      <mediaDescription><multimedia type="logo_unrestricted" mimeValue="image/png" url="http://epg.example.de/logos/swr3_600.png" width="600" height="600"/></mediaDescription>
      <mediaDescription><multimedia type="logo_colour_rectangle" url="/logos/swr3_112.png"/></mediaDescription>
      <genre href="urn:tva:metadata:cs:ContentCS:2004:3.6.8"><name><![CDATA[Pop & Rock]]></name></genre>
      <bearer id="dab:de0.10ea.d3a3.0" cost="20" mimeValue="audio/aacp" bitrate="96"/>
      <bearer id="dab:de0.10eb.d3a3.0" cost="20"/>
      <bearer id="fm:de0.d3a3.09840" cost="30"/>
      <bearer id="https://liveradio.example.de/swr3/play.aac?quelle=dab&amp;x=1" cost="40" offset="4000" mimeValue="audio/aacp" bitrate="96"/>
      <bearer id="http://liveradio.example.de/swr3/play.mp3" cost="50" mimeValue="audio/mpeg" bitrate="128"/>
      <radiodns fqdn="deswr.radiodns.example.de" serviceIdentifier="swr3"/>
    </service>
    <service>
      <shortName>SWR1</shortName>
      <mediumName>SWR1 BW</mediumName>
      <bearer id="dab:de0.10ea.d301.0" cost="20"/>
      <bearer id="http://liveradio.example.de/swr1/master.m3u8" cost="40" mimeValue="application/x-mpegURL"/>
    </service>
    <service>
      <shortName>Nur Web</shortName>
      <bearer id="http://liveradio.example.de/web.mp3" mimeValue="audio/mpeg" bitrate="128"/>
    </service>
  </services>
</serviceInformation>
"""

    val XSI = """<?xml version="1.0" encoding="UTF-8"?>
<epg:serviceInformation xmlns:epg="http://www.worlddab.org/schemas/epg" system="DAB">
  <epg:services>
    <epg:service version="1">
      <epg:serviceID id="de0.10a5.d313.0" type="primary"/>
      <epg:shortName xml:lang="de">BAYERN 3</epg:shortName>
      <epg:mediaDescription>
        <epg:multimedia mime="image/png" width="320" height="320" url="/img/b3.png"/>
        <epg:multimedia mime="image/svg+xml" width="320" height="320" url="/img/b3"/>
      </epg:mediaDescription>
      <epg:bearer id="http://streams.example.de/bayern3_2.mp3" mime="audio/mpeg" bitrate="128"/>
    </epg:service>
  </epg:services>
</epg:serviceInformation>
"""
}
