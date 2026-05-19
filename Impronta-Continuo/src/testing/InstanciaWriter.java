package testing;

import java.io.FileWriter;
import java.io.IOException;

import com.vividsolutions.jts.geom.Coordinate;

import impronta.Instancia;
import impronta.Restriccion;
import impronta.Semilla;

public class InstanciaWriter
{
	public static void write(Instancia instancia, String filename, int factor)
	{
		System.out.println("Escribiendo instancia " + filename);
		try
		{
			FileWriter writer = new FileWriter(filename);
			writer.write("<Parámetros>\r\n");
			writer.write("  <Esfuerzo_horizontal_mínimo Ángulo=\"0\" Tolerancia=\"0\" MaxTiempoModelo=\"1200\" MaxTiempoSolver=\"600\" Nx=\"1\" Ny=\"1\"/>\r\n");
			
			escribirPerimetro(instancia, writer, factor);
			escribirSemillas(instancia, writer, factor);
			escribirRestricciones(instancia, writer, factor);
					
			writer.write("</Parámetros>\r\n");
			writer.close();
		}
		catch(Exception e)
		{
			e.printStackTrace();
		}
	}
	
	private static void escribirPerimetro(Instancia instancia, FileWriter writer, int factor) throws IOException
	{
		Coordinate[] coords = instancia.getRegion().getEnvolventes().get(0).getCoordinates();
		writer.write("  <Área Capa=\"Yacimiento\" ID=\"1\" Vértices=\"" + coords.length + "\">\r\n");
		
		for(int i=0; i<coords.length; ++i)
			writer.write("    <Vértice X=\"" + (factor * coords[i].x) + "\" Y=\"" + (factor * coords[i].y) + "\" />\r\n");
		
		writer.write("  </Área>\r\n");
	}
	
	private static void escribirSemillas(Instancia instancia, FileWriter writer, int factor) throws IOException
	{
		writer.write("  <Semillas Cantidad=\"" + instancia.getSemillas().size() + "\">\r\n");

		for(int i=0; i<instancia.getSemillas().size(); ++i)
		{
			Semilla semilla = instancia.getSemilla(i);
			
			writer.write("    <Semilla ID=\"Semilla " + (i+1) + "\" Coeficiente=\"1\">\r\n");
			writer.write("      <PAD Largo=\"" + (factor * semilla.getLargo()) + "\" Ancho=\"" + (factor * semilla.getAncho()) + "\" />\r\n");
			writer.write("      <LOCACION Largo=\"" + (factor * semilla.getLargoLocacion()) + "\" Ancho=\"" + (factor * semilla.getAnchoLocacion()) + "\" Tolerancia=\"0\"/>\r\n");
		    writer.write("    </Semilla>\r\n");
		}
		
		writer.write("  </Semillas>\r\n");
	}

	private static void escribirRestricciones(Instancia instancia, FileWriter writer, int factor) throws IOException
	{
		writer.write("  <Restricciones Cantidad=\"" + instancia.getRestricciones().size() + "\">");
		
		for(int i=0; i<instancia.getRestricciones().size(); ++i)
		{
			Restriccion restriccion = instancia.getRestricciones().get(i);
			Coordinate[] coords = restriccion.getPolygon().getCoordinates();
			
			writer.write("    <Restricción ID=\"" + (i+1) + "\" Vértices=\"" + coords.length + "\" Ring=\"1\">\r\n");
			for(int j=0; j<coords.length; ++j)
				writer.write("    <Vértice X=\"" + (factor * coords[j].x) + "\" Y=\"" + (factor * coords[j].y) + "\" />\r\n");

			writer.write("    </Restricción>\r\n");
		}

		writer.write("  </Restricciones>\r\n");
	}
}
